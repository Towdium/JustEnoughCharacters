#!/usr/bin/env python3
"""
Check JECh compat-harness suites for upstream Modrinth / CurseForge mod updates
and optionally patch locked version/file_id lines in-place.

Zero external Python dependencies (Python 3 stdlib only).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

USER_AGENT = "JECh-Compat-Harness/1.0 (https://github.com/Towdium/JustEnoughCharacters)"

CF_LOADER_TYPE = {
    "forge": 1,
    "fabric": 4,
    "quilt": 5,
    "neoforge": 6,
}


def http_get_json(url: str, headers: dict[str, str] | None = None, retries: int = 3) -> Any:
    hdrs = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    last_err: Exception | None = None
    for attempt in range(retries):
        req = urllib.request.Request(url, headers=hdrs)
        try:
            with urllib.request.urlopen(req, timeout=25) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as e:
            last_err = e
            if e.code in (429, 500, 502, 503, 504) and attempt + 1 < retries:
                time.sleep(1.5 * (attempt + 1))
                continue
            raise
        except Exception as e:
            last_err = e
            if attempt + 1 < retries:
                time.sleep(1.0 * (attempt + 1))
                continue
            raise
    if last_err:
        raise last_err
    return None


def parse_suite_mods(suite_path: Path, suites_root: Path) -> dict[str, Any]:
    lines = suite_path.read_text(encoding="utf-8", errors="replace").splitlines()
    rel = suite_path.relative_to(suites_root.parent).as_posix()

    suite_id = suite_path.stem
    mc_version = "1.21.1"
    loader = "fabric" if "/fabric/" in rel else ("forge" if "/forge/" in rel else "neoforge")
    status = "active"

    for line in lines[:40]:
        if m := re.match(r"^id:\s*(\S+)", line):
            suite_id = m.group(1).strip("'\"")
        elif m := re.match(r"^mc_version:\s*(\S+)", line):
            mc_version = m.group(1).strip("'\"")
        elif m := re.match(r"^loader:\s*(\S+)", line):
            loader = m.group(1).strip("'\"")
        elif m := re.match(r"^status:\s*(\S+)", line):
            status = m.group(1).strip("'\"")

    mods: list[dict[str, Any]] = []
    in_mods = False
    mods_indent = -1
    cur: dict[str, Any] | None = None

    for idx, raw_line in enumerate(lines):
        stripped = raw_line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        indent = len(raw_line) - len(raw_line.lstrip(" "))

        if not in_mods:
            if stripped == "mods:":
                in_mods = True
                mods_indent = indent
            continue

        if indent <= mods_indent:
            if cur:
                mods.append(cur)
                cur = None
            break

        if stripped.startswith("- "):
            if cur:
                mods.append(cur)
            cur = {"start_line": idx}
            rest = stripped[2:].strip()
            if ":" in rest:
                k, _, v = rest.partition(":")
                cur[k.strip()] = v.split("#", 1)[0].strip().strip("'\"")
                cur[f"{k.strip()}_line"] = idx
            continue

        if cur is not None and ":" in stripped:
            k, _, v = stripped.partition(":")
            key = k.strip()
            val = v.split("#", 1)[0].strip().strip("'\"")
            cur[key] = val
            cur[f"{key}_line"] = idx

    if cur:
        mods.append(cur)

    return {
        "path": rel,
        "suite_id": suite_id,
        "mc_version": mc_version,
        "loader": loader,
        "status": status,
        "mods": mods,
    }


def query_latest_modrinth(
    slug: str,
    mc_version: str,
    loader: str,
    strategy: str,
    cache: dict[tuple[str, ...], dict[str, Any] | None],
) -> dict[str, Any] | None:
    key = ("modrinth", slug.lower(), mc_version, loader, strategy)
    if key in cache:
        return cache[key]

    params = {
        "game_versions": json.dumps([mc_version]),
        "loaders": json.dumps([loader]),
    }
    url = f"https://api.modrinth.com/v2/project/{urllib.parse.quote(slug)}/version?{urllib.parse.urlencode(params)}"
    try:
        versions = http_get_json(url)
    except Exception as e:
        print(f"[warn] Modrinth lookup failed for {slug} ({mc_version}/{loader}): {e}", file=sys.stderr)
        cache[key] = None
        return None

    if not versions:
        cache[key] = None
        return None

    candidates = versions
    if strategy == "latest_release":
        releases = [v for v in versions if v.get("version_type") == "release"]
        if releases:
            candidates = releases

    # Modrinth returns newest first, sort by date_published desc to be explicit
    candidates.sort(key=lambda v: v.get("date_published", ""), reverse=True)
    chosen = candidates[0]
    files = chosen.get("files", [])
    primary = next((f for f in files if f.get("primary")), files[0] if files else {})
    result = {
        "version_id": str(chosen.get("id", "")),
        "version_number": str(chosen.get("version_number", "")),
        "filename": str(primary.get("filename", "")),
    }
    cache[key] = result
    return result


def query_latest_curseforge(
    project_id: str,
    mc_version: str,
    loader: str,
    strategy: str,
    api_key: str,
    cache: dict[tuple[str, ...], dict[str, Any] | None],
) -> dict[str, Any] | None:
    if not api_key:
        return None
    key = ("curseforge", str(project_id), mc_version, loader, strategy)
    if key in cache:
        return cache[key]

    q: dict[str, str] = {"pageSize": "25", "gameVersion": mc_version}
    if loader in CF_LOADER_TYPE:
        q["modLoaderType"] = str(CF_LOADER_TYPE[loader])
    url = f"https://api.curseforge.com/v1/mods/{project_id}/files?{urllib.parse.urlencode(q)}"
    try:
        files = http_get_json(url, headers={"x-api-key": api_key}).get("data", [])
    except Exception as e:
        print(f"[warn] CurseForge lookup failed for project_id={project_id} ({mc_version}/{loader}): {e}", file=sys.stderr)
        cache[key] = None
        return None

    if not files:
        cache[key] = None
        return None

    candidates = files
    if strategy == "latest_release":
        releases = [f for f in files if f.get("releaseType") == 1]
        if releases:
            candidates = releases

    candidates.sort(key=lambda f: (f.get("fileDate", ""), int(f.get("id", 0))), reverse=True)
    chosen = candidates[0]
    result = {
        "file_id": str(chosen.get("id", "")),
        "filename": str(chosen.get("fileName", "")),
    }
    cache[key] = result
    return result


def check_updates(
    suites_dir: Path,
    api_key: str,
    max_suites_per_loader: int,
    mc_version_filter: str = "",
) -> dict[str, Any]:
    cache: dict[tuple[str, ...], dict[str, Any] | None] = {}
    suite_paths = [
        p for p in sorted(suites_dir.rglob("*.yaml"))
        if "scenes" not in p.relative_to(suites_dir).parts
    ]

    updated_suites: dict[str, dict[str, Any]] = {}
    neoforge_list: list[str] = []
    fabric_list: list[str] = []
    checked_count = 0
    skipped_incompatible = 0

    for sp in suite_paths:
        parsed = parse_suite_mods(sp, suites_dir)
        if mc_version_filter and parsed["mc_version"] != mc_version_filter:
            continue
        if parsed["status"] == "incompatible":
            skipped_incompatible += 1
            continue
        checked_count += 1

        changes: list[dict[str, Any]] = []
        for mod in parsed["mods"]:
            source = mod.get("source", "").lower()
            strategy = mod.get("version_strategy", "latest_release").lower()
            name = mod.get("name", "")
            if source == "modrinth":
                slug = mod.get("slug", "")
                cur_ver = mod.get("version", "")
                if not slug or not cur_ver:
                    continue
                latest = query_latest_modrinth(slug, parsed["mc_version"], parsed["loader"], strategy, cache)
                if latest and latest["version_id"] and latest["version_id"] != cur_ver:
                    changes.append(
                        {
                            "name": name or slug,
                            "source": "modrinth",
                            "slug": slug,
                            "old_version": cur_ver,
                            "new_version": latest["version_id"],
                            "new_filename": latest["filename"],
                            "line_index": mod.get("version_line"),
                        }
                    )
            elif source == "curseforge":
                pid = mod.get("project_id", "")
                cur_fid = mod.get("file_id", "")
                if not pid or not cur_fid:
                    continue
                latest = query_latest_curseforge(pid, parsed["mc_version"], parsed["loader"], strategy, api_key, cache)
                if latest and latest["file_id"] and str(latest["file_id"]) != str(cur_fid):
                    changes.append(
                        {
                            "name": name or f"cf-{pid}",
                            "source": "curseforge",
                            "project_id": str(pid),
                            "old_version": str(cur_fid),
                            "new_version": str(latest["file_id"]),
                            "new_filename": latest["filename"],
                            "line_index": mod.get("file_id_line"),
                        }
                    )

        if changes:
            rel = parsed["path"]
            loader = parsed["loader"]
            if loader == "fabric":
                if max_suites_per_loader <= 0 or len(fabric_list) < max_suites_per_loader:
                    fabric_list.append(rel)
                    updated_suites[rel] = {
                        "path": rel,
                        "suite_id": parsed["suite_id"],
                        "mc_version": parsed["mc_version"],
                        "loader": loader,
                        "changes": changes,
                    }
            else:
                if max_suites_per_loader <= 0 or len(neoforge_list) < max_suites_per_loader:
                    neoforge_list.append(rel)
                    updated_suites[rel] = {
                        "path": rel,
                        "suite_id": parsed["suite_id"],
                        "mc_version": parsed["mc_version"],
                        "loader": loader,
                        "changes": changes,
                    }

    return {
        "mc_version": mc_version_filter or "all",
        "checked_suites": checked_count,
        "skipped_incompatible": skipped_incompatible,
        "unique_mod_lookups": len(cache),
        "neoforge_suites": neoforge_list,
        "fabric_suites": fabric_list,
        "has_updates": bool(neoforge_list or fabric_list),
        "suites": updated_suites,
    }


def apply_updates(repo_root: Path, updates: dict[str, Any], only_suites: set[str] | None) -> list[str]:
    touched: list[str] = []
    for rel, info in updates.get("suites", {}).items():
        if only_suites is not None and rel not in only_suites:
            continue
        target = repo_root / rel
        if not target.is_file():
            continue
        lines = target.read_text(encoding="utf-8").splitlines()
        modified = False
        for ch in info.get("changes", []):
            idx = ch.get("line_index")
            if idx is None or not (0 <= idx < len(lines)):
                continue
            orig = lines[idx]
            indent = orig[: len(orig) - len(orig.lstrip(" "))]
            fname = ch.get("new_filename", "")
            comment = f" # {fname}" if fname else ""
            if ch["source"] == "modrinth" and str(ch["old_version"]) in orig:
                lines[idx] = f'{indent}version: "{ch["new_version"]}"{comment}'
                modified = True
            elif ch["source"] == "curseforge" and str(ch["old_version"]) in orig:
                lines[idx] = f'{indent}file_id: {ch["new_version"]}{comment}'
                modified = True
        if modified:
            target.write_text("\n".join(lines) + "\n", encoding="utf-8")
            touched.append(rel)
    return touched


def main() -> int:
    parser = argparse.ArgumentParser(description="Detect and apply upstream mod updates for JECh compat-harness suites.")
    parser.add_argument("--suites-dir", default="suites", help="Path to suites directory")
    parser.add_argument("--mc-version", default="", help="Optional MC version filter (e.g. 1.21.1, 1.21.10)")
    parser.add_argument("--repo-root", default=".", help="Path to compat-harness root when using --apply")
    parser.add_argument("--max-suites-per-loader", type=int, default=25, help="Cap updated suites per loader per run (0=unlimited)")
    parser.add_argument("--json-out", default="", help="Write check results to JSON")
    parser.add_argument("--apply", default="", help="Path to updates.json to apply in-place")
    parser.add_argument("--only-suites", default="", help="Comma-separated relative suite paths to patch when using --apply")
    args = parser.parse_args()

    if args.apply:
        updates = json.loads(Path(args.apply).read_text(encoding="utf-8"))
        only = {s.strip() for s in args.only_suites.split(",") if s.strip()} if args.only_suites else None
        touched = apply_updates(Path(args.repo_root), updates, only)
        print(f"Patched {len(touched)} suite file(s): {', '.join(touched)}")
        return 0

    api_key = os.environ.get("CF_API_KEY", "").strip()
    result = check_updates(Path(args.suites_dir), api_key, args.max_suites_per_loader, args.mc_version.strip())
    if args.json_out:
        Path(args.json_out).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
