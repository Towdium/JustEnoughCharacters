#!/usr/bin/env python3
"""
Auto-generates the JECh multi-version Mod Compatibility Matrix (COMPATIBILITY.md)
and optionally updates the summary block in README.md.

Zero external dependencies (Python 3.9+ stdlib only).

Data sources (all read automatically):
  1. compat-harness suites: suites/<mc_version>/<loader>/*.yaml
     - Verified automated tests -> ✅
     - status: incompatible -> ⚠️ (headless/harness-only skip) or ❌ (true incompatible)
     - Extracts Modrinth slug / CurseForge project_id automatically
  2. JECh branch target configs:
     - 1.21.9+ (moderner/generate.yaml)
     - 1.21.1  (1.21.1-phonin/generate.yaml)
     - 1.20    (multiple-version/generate.yaml + 1.20.1/version_generate.yaml)
     - 1.12.0  (1.12.0/src/main/java/me/towdium/jecharacters/JechConfig.java)
  3. compat-matrix-meta.json:
     - Canonical display names, package-prefix grouping, platform IDs, explicit overrides
  4. Optional Modrinth v2 + CurseForge v1 API availability check (--query-apis):
     - Distinguishes '-' (mod has no release for that MC version) vs '?' (mod has a release
       but JECh has no target yet) vs 'Y' (JECh has target & mod exists for that MC version).
"""

import argparse
import collections
import datetime
import glob
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

STATUS_SUPPORTED = "Y"
STATUS_UNSUPPORTED = "N"
STATUS_NO_VERSION = "-"
STATUS_NA = "NA"
STATUS_UNKNOWN = "?"

TARGET_LINE_RE = re.compile(
    r"""^["']([a-zA-Z0-9_.$]+):[^"']+["']\s*,?\s*(?:#|//)?\s*(.*)$"""
)

# Clean up trailing "(since ...)", "(verified on ...)", "(Legacy...)" from comments
COMMENT_CLEAN_RE = re.compile(
    r"""\s*[\(（]\s*(?:since|verified\s+on|legacy|fabric|mojmap|mc\s*\d|1\.\d|26\.)[^\)）]*[\)）]""",
    re.IGNORECASE,
)


def clean_comment_name(comment: str, fallback_pkg: str) -> str:
    if not comment:
        return fallback_pkg
    name = comment.strip()
    # Strip trailing notes after colon like "magichem start: ..."
    name = re.sub(r"\s+(?:start|end):.*$", "", name, flags=re.IGNORECASE)
    # Strip trailing parenthetical version/legacy annotations repeatedly
    for _ in range(3):
        new_name = COMMENT_CLEAN_RE.sub("", name).strip()
        if new_name == name:
            break
        name = new_name
    # Strip trailing parenthetical sub-feature like "Apotheosis (Gem Case)" before stripping unparenthesized notes
    base = re.sub(r"\s*[\(（][^\)）]*[\)）]\s*$", "", name).strip()
    if len(base) >= 3:
        name = base
    # Strip trailing "Since x.y.z" / "verified on ..." / "legacy ..."
    name = re.sub(r"\s*,?\s*(?:since|verified\s+on|legacy)\b.*$", "", name, flags=re.IGNORECASE).strip()
    # Strip any leftover unclosed parenthetical fragment e.g. "AE2 Utility (Recipe Finder"
    if "(" in name and ")" not in name:
        cand = name.split("(", 1)[0].strip()
        if len(cand) >= 3:
            name = cand
    if "（" in name and "）" not in name:
        cand = name.split("（", 1)[0].strip()
        if len(cand) >= 3:
            name = cand
    name = name.rstrip(" ,;:-—(")
    return name or fallback_pkg


def slugify_key(name: str) -> str:
    s = name.lower().strip()
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    return s or "unknown"


COMMON_DEP_SLUGS = {
    "jei", "ae2", "create", "fabric-api", "cloth-config", "architectury-api",
    "geckolib", "kotlin-for-forge", "curios", "guideme", "flib", "balm",
    "bookshelf", "placebo", "collective", "puzzles-lib", "forge-config-api-port",
    "supermartijn642s-core-lib", "supermartijn642s-config-lib", "titanium",
    "moonlight", "terrablender", "citadel", "patchouli", "modmenu", "rei", "emi",
    "smartbrainlib", "playeranimator", "resourceful-lib", "resourceful-config",
    "botarium", "corgilib", "octo-lib", "owo-lib", "yacl", "searchables",
    "mekanism", "ars-nouveau", "sophisticated-core", "accessories", "trinkets",
    "ldlib2", "ldlib", "glodium", "kotlinforforge", "coroutil", "fzzy-config",
}


def parse_suite_yaml(path: str) -> dict:
    """Lightweight line-based parser for jech-compat-harness suite YAML files."""
    info = {
        "id": os.path.splitext(os.path.basename(path))[0],
        "mc_version": None,
        "loader": None,
        "status": "active",
        "skip_reason": "",
        "description": "",
        "modrinth": None,
        "curseforge": None,
        "caller_prefixes": [],
    }
    in_mods = False
    cur_mod = {}
    all_mods = []

    def flush_mod():
        nonlocal cur_mod
        if not cur_mod:
            return
        all_mods.append(dict(cur_mod))
        cur_mod = {}

    with open(path, encoding="utf-8") as f:
        for raw in f:
            line = raw.rstrip("\n")
            stripped = line.strip()
            if not stripped or stripped.startswith("#"):
                continue

            # Top-level scalars
            if not line.startswith(" "):
                flush_mod()
                in_mods = False
                m = re.match(r'^([a-zA-Z0-9_]+):\s*(.*)$', stripped)
                if m:
                    k, v = m.group(1), m.group(2).strip()
                    v = re.sub(r'\s+#.*$', '', v).strip().strip('"').strip("'")
                    if k in ("id", "mc_version", "loader", "status", "skip_reason", "description"):
                        info[k] = v
                continue

            if stripped == "mods:":
                in_mods = True
                continue

            if in_mods:
                if re.match(r"^\s{2}[a-zA-Z]", line) and not stripped.startswith("-"):
                    flush_mod()
                    in_mods = False
                elif stripped.startswith("- "):
                    flush_mod()
                    rest = stripped[2:].strip()
                    if ":" in rest:
                        k, v = rest.split(":", 1)
                        cur_mod[k.strip()] = re.sub(r'\s+#.*$', '', v).strip().strip('"').strip("'")
                elif ":" in stripped:
                    k, v = stripped.split(":", 1)
                    cur_mod[k.strip()] = re.sub(r'\s+#.*$', '', v).strip().strip('"').strip("'")

            m_cp = re.match(r'caller_prefix:\s*["\']?([^"\'#\s]+)', stripped)
            if m_cp:
                info["caller_prefixes"].append(m_cp.group(1))

    flush_mod()

    # Pick the subject mod rather than a prerequisite dependency (exact match > longest match > last non-dep)
    norm_sid = re.sub(r"[^a-z0-9]", "", info["id"].lower())
    primary = None
    best_score = -1
    for m_obj in all_mods:
        slug = (m_obj.get("slug") or "").lower()
        norm_slug = re.sub(r"[^a-z0-9]", "", slug)
        if not norm_slug:
            continue
        if norm_slug == norm_sid:
            primary = m_obj
            best_score = 10000
            break
        if norm_sid in norm_slug or norm_slug in norm_sid:
            score = len(norm_slug)
            if score > best_score:
                best_score = score
                primary = m_obj
    if primary is None:
        non_deps = [m_obj for m_obj in all_mods if (m_obj.get("slug") or "").lower() not in COMMON_DEP_SLUGS]
        if non_deps:
            primary = non_deps[-1]
        elif all_mods:
            primary = all_mods[-1]

    if primary:
        src = primary.get("source", "")
        if src == "modrinth" and primary.get("slug"):
            info["modrinth"] = primary["slug"]
        elif src == "curseforge" and primary.get("project_id"):
            try:
                info["curseforge"] = int(primary["project_id"])
            except ValueError:
                pass
    return info


def extract_branch_targets(paths: list) -> list:
    """Returns list of (class_name, comment) from generate.yaml / JechConfig.java files."""
    targets = []
    for p in paths:
        if not p or not os.path.exists(p):
            continue
        with open(p, encoding="utf-8", errors="replace") as f:
            for line in f:
                s = line.strip()
                m = TARGET_LINE_RE.match(s)
                if m:
                    targets.append((m.group(1), m.group(2).strip()))
    return targets


def fetch_modrinth_projects_batch(slugs: list, timeout: int = 15) -> dict:
    """Batch-fetch game_versions for up to 50 Modrinth slugs in a single HTTP request."""
    result = {}
    if not slugs:
        return result
    for i in range(0, len(slugs), 40):
        chunk = slugs[i : i + 40]
        ids_param = urllib.parse.quote(json.dumps(chunk, separators=(",", ":")))
        url = f"https://api.modrinth.com/v2/projects?ids={ids_param}"
        req = urllib.request.Request(
            url,
            headers={"User-Agent": "JustEnoughCharacters-CompatMatrix/1.0 (github.com/Towdium/JustEnoughCharacters)"},
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                data = json.loads(resp.read().decode("utf-8"))
            for proj in data:
                slug = (proj.get("slug") or "").lower()
                pid = (proj.get("id") or "").lower()
                gvs = sorted(set(proj.get("game_versions") or []))
                if slug:
                    result[slug] = gvs
                if pid:
                    result[pid] = gvs
        except Exception as e:
            print(f"[compat-matrix] Modrinth batch error ({len(chunk)} slugs): {e}", file=sys.stderr)
    return result


def fetch_curseforge_versions(project_id: int, api_key: str, timeout: int = 12):
    if not api_key:
        return None
    url = f"https://api.curseforge.com/v1/mods/{project_id}"
    req = urllib.request.Request(
        url,
        headers={
            "x-api-key": api_key,
            "Accept": "application/json",
            "User-Agent": "JustEnoughCharacters-CompatMatrix/1.0",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            data = json.loads(resp.read().decode("utf-8")).get("data", {})
        mc_vers = set()
        for f in data.get("latestFilesIndexes", []):
            gv = f.get("gameVersion")
            if gv:
                mc_vers.add(gv)
        for f in data.get("latestFiles", []):
            for gv in f.get("gameVersions", []):
                if re.match(r"^\d+\.\d+", gv):
                    mc_vers.add(gv)
        return sorted(mc_vers)
    except Exception:
        return None


def version_supported_by_mod(available_versions: list, target_mc_versions: list) -> bool:
    avail = set(available_versions)
    for tv in target_mc_versions:
        if tv in avail:
            return True
        # Match minor series like "1.20" -> "1.20.1", "1.12" -> "1.12.2"
        if tv in ("1.20", "1.21", "1.19", "1.18", "1.16", "1.12", "26.1"):
            prefix = tv + "."
            if any(v.startswith(prefix) for v in avail):
                return True
    return False


def main():
    parser = argparse.ArgumentParser(description="Generate JECh multi-version Mod Compatibility Matrix.")
    parser.add_argument("--harness-dir", default=".", help="Path to jech-compat-harness repo root")
    parser.add_argument("--meta", default=None, help="Path to compat-matrix-meta.json")
    parser.add_argument("--branch-26", default=None, help="Path to 1.21.9+ (moderner) generate.yaml")
    parser.add_argument("--branch-21", default=None, help="Path to 1.21.1 generate.yaml")
    parser.add_argument("--branch-20", nargs="*", default=None, help="Paths to 1.20 generate.yaml files")
    parser.add_argument("--branch-12", default=None, help="Path to 1.12.0 JechConfig.java")
    parser.add_argument("--output", default=None, help="Output Markdown path (defaults to <harness-dir>/templates/main-branch/COMPATIBILITY.md)")
    parser.add_argument("--json-output", default=None, help="Optional JSON snapshot output path")
    parser.add_argument("--update-readme", default=None, help="Optional README.md to update summary block")
    parser.add_argument("--cache", default=None, help="API cache JSON path (defaults to <harness-dir>/.compat-watch/mod-availability-cache.json)")
    parser.add_argument("--query-apis", action="store_true", help="Query Modrinth/CurseForge APIs for MC version availability")
    parser.add_argument("--cache-ttl-hours", type=int, default=24, help="API cache TTL in hours")
    args = parser.parse_args()

    harness_dir = os.path.abspath(args.harness_dir)
    parent_dir = os.path.dirname(harness_dir)

    meta_path = args.meta or os.path.join(harness_dir, "compat-matrix-meta.json")
    with open(meta_path, encoding="utf-8") as f:
        meta = json.load(f)

    columns = meta["columns"]
    meta_mods = meta["mods"]

    # Auto-discover sibling repos if paths not explicitly provided
    mv_dir = os.path.join(parent_dir, "multiple-version")
    branch_files = {
        "1.21.9+": [args.branch_26 or os.path.join(parent_dir, "moderner", "generate.yaml")],
        "1.21.1": [args.branch_21 or os.path.join(parent_dir, "1.21.1-phonin", "generate.yaml")],
        "multiple-version": args.branch_20 if args.branch_20 is not None else [
            os.path.join(mv_dir, "generate.yaml"),
        ],
        "1.20": args.branch_20 if args.branch_20 is not None else [
            os.path.join(mv_dir, "generate.yaml"),
            os.path.join(mv_dir, "1.20.1", "version_generate.yaml"),
        ],
        "1.12.0": [args.branch_12 or os.path.join(parent_dir, "1.12.0", "src", "main", "java", "me", "towdium", "jecharacters", "JechConfig.java")],
    }
    col_specific_files = {}
    for mv_ver in ("1.20.1", "1.19.2", "1.18.2", "1.16.5"):
        col_specific_files[mv_ver] = [
            os.path.join(mv_dir, mv_ver, "version_generate.yaml"),
            os.path.join(mv_dir, mv_ver, "forge", "platform_generate.yaml"),
            os.path.join(mv_dir, mv_ver, "fabric", "platform_generate.yaml"),
        ]

    # Build lookup indexes from meta_mods
    prefix_rules = []
    suite_id_to_mod = {}
    name_to_mod = {}
    mods = {}

    for mod_key, cfg in meta_mods.items():
        mods[mod_key] = {
            "key": mod_key,
            "name": cfg["name"],
            "builtin": bool(cfg.get("builtin", False)),
            "modrinth": cfg.get("modrinth"),
            "curseforge": cfg.get("curseforge"),
            "url": cfg.get("url"),
            "overrides": dict(cfg.get("overrides", {})),
            "branches": set(),
            "col_targets": set(),
            "suites": collections.defaultdict(list),  # col_id -> list of suite dicts
            "target_count": collections.Counter(),
        }
        name_to_mod[cfg["name"].lower()] = mod_key
        for sid in cfg.get("suite_ids", []):
            suite_id_to_mod[sid.lower()] = mod_key
        for pfx in cfg.get("package_prefixes", []):
            prefix_rules.append((pfx, mod_key))

    # Longest prefix first
    prefix_rules.sort(key=lambda x: len(x[0]), reverse=True)

    def resolve_mod_by_class(cls_name: str, comment: str) -> str:
        for pfx, mod_key in prefix_rules:
            if cls_name == pfx or cls_name.startswith(pfx):
                return mod_key
        clean = clean_comment_name(comment, ".".join(cls_name.split(".")[:3]))
        low = clean.lower()
        if low in name_to_mod:
            return name_to_mod[low]
        key = slugify_key(clean)
        if key not in mods:
            mods[key] = {
                "key": key,
                "name": clean,
                "builtin": False,
                "modrinth": None,
                "curseforge": None,
                "url": None,
                "overrides": {},
                "branches": set(),
            "col_targets": set(),
                "suites": collections.defaultdict(list),
                "target_count": collections.Counter(),
            }
            name_to_mod[low] = key
        return key

    # 1. Scan all branch target files
    loaded_branches = {}
    observed_classes = []  # (cls_name, mod_key)
    for branch_name, paths in branch_files.items():
        existing = [p for p in paths if p and os.path.exists(p)]
        loaded_branches[branch_name] = len(existing) > 0
        for cls_name, comment in extract_branch_targets(existing):
            mod_key = resolve_mod_by_class(cls_name, comment)
            mods[mod_key]["branches"].add(branch_name)
            mods[mod_key]["target_count"][branch_name] += 1
            observed_classes.append((cls_name, mod_key))
    for col_id, paths in col_specific_files.items():
        existing = [p for p in paths if p and os.path.exists(p)]
        for cls_name, comment in extract_branch_targets(existing):
            mod_key = resolve_mod_by_class(cls_name, comment)
            mods[mod_key]["col_targets"].add(col_id)
            mods[mod_key]["target_count"][col_id] += 1
            observed_classes.append((cls_name, mod_key))

    # 2. Scan all compat-harness suites
    mc_to_col_id = {}
    for c in columns:
        mc_to_col_id[c["id"]] = c["id"]
        for mv in c.get("mc_versions", []):
            mc_to_col_id.setdefault(mv, c["id"])
    suites_root = os.path.join(harness_dir, "suites")
    for suite_path in sorted(glob.glob(os.path.join(suites_root, "*", "*", "*.yaml"))):
        rel = os.path.relpath(suite_path, suites_root).split(os.sep)
        if len(rel) != 3:
            continue
        mc_ver, loader, _ = rel
        if loader == "scenes":
            continue
        col_id = mc_to_col_id.get(mc_ver)
        if not col_id:
            continue
        s = parse_suite_yaml(suite_path)
        sid = s["id"].lower()

        mod_key = suite_id_to_mod.get(sid)
        if not mod_key:
            # Try matching by caller_prefix against explicit prefix_rules
            for cp in s["caller_prefixes"]:
                for pfx, mk in prefix_rules:
                    if cp.startswith(pfx) or pfx.startswith(cp):
                        mod_key = mk
                        break
                if mod_key:
                    break
        if not mod_key:
            # Try matching by caller_prefix against classes observed in generate.yaml
            for cp in s["caller_prefixes"]:
                for cls_name, mk in observed_classes:
                    if cls_name.startswith(cp) or cp.startswith(cls_name):
                        mod_key = mk
                        break
                if mod_key:
                    break
        if not mod_key:
            # Match by existing mod key or normalized key
            if sid in mods:
                mod_key = sid
            else:
                norm_sid = sid.replace("_", "")
                for mk in mods:
                    if mk.replace("_", "") == norm_sid:
                        mod_key = mk
                        break
        if not mod_key:
            # Create new entry from suite
            display = sid.replace("_", " ").title()
            mod_key = sid
            mods[mod_key] = {
                "key": mod_key,
                "name": display,
                "builtin": False,
                "modrinth": None,
                "curseforge": None,
                "url": None,
                "overrides": {},
                "branches": set(),
            "col_targets": set(),
                "suites": collections.defaultdict(list),
                "target_count": collections.Counter(),
            }

        report_status = None
        report_candidates = [
            os.path.join(harness_dir, "runs", mc_ver, loader, s["id"], "compat-out", "report.json"),
        ]
        if mc_ver == "1.21.1":
            report_candidates.append(
                os.path.join(harness_dir, "runs", s["id"], "compat-out", "report.json")
            )
        for rp in report_candidates:
            if os.path.exists(rp):
                try:
                    with open(rp, encoding="utf-8") as rf:
                        report_status = json.load(rf).get("status")
                    break
                except Exception:
                    pass

        m_entry = mods[mod_key]
        m_entry["suites"][col_id].append({
            "id": s["id"],
            "loader": loader,
            "status": s["status"],
            "skip_reason": s["skip_reason"],
            "report_status": report_status,
        })
        if s["modrinth"] and not m_entry["modrinth"]:
            m_entry["modrinth"] = s["modrinth"]
        if s["curseforge"] and not m_entry["curseforge"]:
            m_entry["curseforge"] = s["curseforge"]

    # 3. Load / refresh platform MC version availability cache
    cache_path = os.path.abspath(args.cache) if args.cache else os.path.join(harness_dir, ".compat-watch/mod-availability-cache.json")
    cache = {}
    if os.path.exists(cache_path):
        try:
            with open(cache_path, encoding="utf-8") as f:
                cache = json.load(f)
        except Exception:
            cache = {}

    now_ts = time.time()
    ttl_sec = args.cache_ttl_hours * 3600
    cf_api_key = os.environ.get("CF_API_KEY", "").strip()
    cache_dirty = False

    if args.query_apis:
        need_mr = []
        need_cf = []
        for mod_key, m_entry in sorted(mods.items()):
            if m_entry["builtin"]:
                continue
            cached = cache.get(mod_key)
            if cached and (now_ts - cached.get("ts", 0) < ttl_sec):
                continue
            if m_entry["modrinth"]:
                need_mr.append((mod_key, m_entry["modrinth"]))
            if m_entry["curseforge"] and cf_api_key:
                need_cf.append((mod_key, m_entry["curseforge"]))

        mr_map = fetch_modrinth_projects_batch([slug for _, slug in need_mr]) if need_mr else {}
        merged = collections.defaultdict(set)
        got_keys = set()

        for mod_key, slug in need_mr:
            gvs = mr_map.get(slug.lower())
            if gvs is not None:
                merged[mod_key].update(gvs)
                got_keys.add(mod_key)

        for mod_key, cf_id in need_cf:
            cf_vers = fetch_curseforge_versions(cf_id, cf_api_key)
            if cf_vers is not None:
                merged[mod_key].update(cf_vers)
                got_keys.add(mod_key)

        for mod_key in got_keys:
            cache[mod_key] = {"ts": now_ts, "versions": sorted(merged[mod_key])}
            cache_dirty = True

        if cache_dirty:
            os.makedirs(os.path.dirname(cache_path), exist_ok=True)
            with open(cache_path, "w", encoding="utf-8") as f:
                json.dump(cache, f, indent=2, ensure_ascii=False)
        print(f"[compat-matrix] API queries refreshed: {len(got_keys)}, cached total: {len(cache)}")

    # 4. Compute status matrix
    matrix_rows = []
    col_stats = {c["id"]: collections.Counter() for c in columns}
    col_tested = {c["id"]: 0 for c in columns}

    for mod_key, m_entry in sorted(mods.items(), key=lambda kv: (0 if kv[1]["builtin"] else 1, kv[1]["name"].lower())):
        row_cells = {}
        avail_vers = cache.get(mod_key, {}).get("versions")

        for col in columns:
            cid = col["id"]
            branch = col["branch"]
            target_mcs = col["mc_versions"]

            suites_here = m_entry["suites"].get(cid, [])
            active_suites = [s for s in suites_here if s["status"] != "incompatible"]
            incompat_suites = [s for s in suites_here if s["status"] == "incompatible"]
            has_branch_target = (branch in m_entry["branches"]) or (cid in m_entry["col_targets"])

            passed_suites = [s for s in active_suites if s.get("report_status") == "PASS"]
            failed_suites = [s for s in active_suites if s.get("report_status") == "FAIL"]
            error_suites = [s for s in active_suites if s.get("report_status") == "ERROR"]
            unrun_suites = [s for s in active_suites if s.get("report_status") is None]

            if passed_suites or failed_suites or (cid == "1.21.1" and active_suites):
                col_tested[cid] += 1

            # Priority 1: explicit override
            if cid in m_entry["overrides"]:
                st = m_entry["overrides"][cid]
                if st == "✅":
                    st = STATUS_SUPPORTED
            else:
                if passed_suites:
                    st = STATUS_SUPPORTED
                elif failed_suites:
                    st = STATUS_UNSUPPORTED
                elif error_suites and not unrun_suites:
                    st = STATUS_UNKNOWN
                elif active_suites:
                    st = STATUS_SUPPORTED if (cid == "1.21.1" or has_branch_target) else STATUS_UNKNOWN
                elif incompat_suites:
                    reasons = " ".join(s.get("skip_reason", "") for s in incompat_suites).lower()
                    if has_branch_target and any(k in reasons for k in ("headless", "awt", "appkit")):
                        st = STATUS_SUPPORTED
                    else:
                        st = STATUS_UNSUPPORTED
                elif has_branch_target:
                    if avail_vers is not None:
                        st = STATUS_SUPPORTED if version_supported_by_mod(avail_vers, target_mcs) else STATUS_NO_VERSION
                    elif branch in ("1.21.9+", "1.21.1") or (branch == "multiple-version" and cid != "1.20.1" and cid not in m_entry["col_targets"]):
                        # Shared branches inherit targets across versions in generate.yaml;
                        # do not claim 'Y' for a specific MC version without suite, version-specific config, or API proof.
                        st = STATUS_NO_VERSION
                    else:
                        st = STATUS_SUPPORTED
                else:
                    if avail_vers is not None and version_supported_by_mod(avail_vers, target_mcs):
                        st = STATUS_UNKNOWN
                    else:
                        st = STATUS_NO_VERSION

            row_cells[cid] = st
            col_stats[cid][st] += 1

        matrix_rows.append({
            "key": mod_key,
            "name": m_entry["name"],
            "modrinth": m_entry["modrinth"],
            "curseforge": m_entry["curseforge"],
            "url": m_entry.get("url"),
            "cells": row_cells,
            "suites": {cid: m_entry["suites"].get(cid, []) for cid in [c["id"] for c in columns]},
        })

    # 5. Render COMPATIBILITY.md
    today = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    lines = [
        "# JustEnoughCharacters 模组兼容性列表",
        "",
        "> 本表根据各分支适配配置、自动化兼容测试结果以及 Modrinth / CurseForge 版本信息自动生成，点击模组名称可直达对应主页。",
        f"> 更新时间：`{today}` | 共收录 **{len(matrix_rows)}** 个模组（含原版搜索）",
        "",
        "## 状态说明",
        "",
        "| 标记 | 含义 |",
        "| :---: | :--- |",
        f"| `{STATUS_SUPPORTED}` | 支持（已通过自动化测试，或已配置对应版本适配目标） |",
        f"| `{STATUS_UNSUPPORTED}` | 暂不支持（自动化测试确认当前版本未触发拼音搜索，或存在已知冲突） |",
        f"| `{STATUS_NO_VERSION}` | 该 MC 版本没有此模组 |",
        f"| `{STATUS_NA}` | 不适用（该版本无对应搜索功能或模组原生已内置拼音搜索） |",
        f"| `{STATUS_UNKNOWN}` | 待确认（模组已有该版本发布，但尚未完成测试或上游存在启动异常） |",
        "",
        "## 版本统计",
        "",
        "| MC 版本 | 分支 | 支持 (`Y`) | 已自动测试 | 暂不支持 (`N`) | 待确认 (`?`) |",
        "| :--- | :--- | :---: | :---: | :---: | :---: |",
    ]

    summary_lines = [
        "| MC 版本 | 分支 | 支持 (`Y`) | 已自动测试 | 暂不支持 (`N`) | 待确认 (`?`) |",
        "| :--- | :--- | :---: | :---: | :---: | :---: |",
    ]

    for col in columns:
        cid = col["id"]
        st = col_stats[cid]
        tested = col_tested[cid]
        lines.append(
            f"| **{col['label']}** | `{col['branch']}` | {st[STATUS_SUPPORTED]} | {tested} | {st[STATUS_UNSUPPORTED]} | {st[STATUS_UNKNOWN]} |"
        )
        summary_lines.append(
            f"| **{col['label']}** | `{col['branch']}` | {st[STATUS_SUPPORTED]} | {tested} | {st[STATUS_UNSUPPORTED]} | {st[STATUS_UNKNOWN]} |"
        )

    lines.extend([
        "",
        "## 兼容性列表",
        "",
        "| 模组 | " + " | ".join(c["label"] for c in columns) + " |",
        "| :--- | " + " | ".join(":---:" for _ in columns) + " |",
    ])

    for row in matrix_rows:
        display = row["name"]
        if row["modrinth"]:
            display = f"[{display}](https://modrinth.com/mod/{row['modrinth']})"
        elif row["curseforge"]:
            display = f"[{display}](https://www.curseforge.com/projects/{row['curseforge']})"
        elif row.get("url"):
            display = f"[{display}]({row['url']})"
        vals = " | ".join(row["cells"][c["id"]] for c in columns)
        lines.append(f"| {display} | {vals} |")

    lines.append("")
    md_content = "\n".join(lines)

    out_path = os.path.abspath(args.output) if args.output else os.path.join(harness_dir, "templates/main-branch/COMPATIBILITY.md")
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as f:
        f.write(md_content)
    print(f"[compat-matrix] Wrote {out_path} ({len(matrix_rows)} mods)")

    if args.json_output:
        jout = os.path.abspath(args.json_output)
        os.makedirs(os.path.dirname(jout), exist_ok=True)
        with open(jout, "w", encoding="utf-8") as f:
            json.dump(
                {
                    "generatedAt": today,
                    "columns": columns,
                    "stats": {cid: {**dict(col_stats[cid]), "tested": col_tested[cid]} for cid in col_stats},
                    "mods": matrix_rows,
                },
                f,
                indent=2,
                ensure_ascii=False,
            )
        print(f"[compat-matrix] Wrote {jout}")

    if args.update_readme:
        rpath = os.path.abspath(args.update_readme)
        if os.path.exists(rpath):
            with open(rpath, encoding="utf-8") as f:
                readme = f.read()
            block = (
                "<!-- COMPAT-MATRIX-SUMMARY:START -->\n"
                f"当前共收录 **{len(matrix_rows)}** 项，完整列表见 **[COMPATIBILITY.md](./COMPATIBILITY.md)**（自动更新）。\n\n"
                + "\n".join(summary_lines)
                + "\n<!-- COMPAT-MATRIX-SUMMARY:END -->"
            )
            pattern = re.compile(
                r"<!-- COMPAT-MATRIX-SUMMARY:START -->.*?<!-- COMPAT-MATRIX-SUMMARY:END -->",
                re.DOTALL,
            )
            if pattern.search(readme):
                new_readme = pattern.sub(block, readme)
                with open(rpath, "w", encoding="utf-8") as f:
                    f.write(new_readme)
                print(f"[compat-matrix] Updated summary block in {rpath}")
            else:
                print(f"[compat-matrix] Markers not found in {rpath}, skipped README update")


if __name__ == "__main__":
    main()
