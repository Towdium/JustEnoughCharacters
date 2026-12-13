#!/usr/bin/env python3
"""
Lightweight standalone JECh bytecode Profiler for CI Issue Triage.

1. Optionally resolves & downloads a mod JAR from Modrinth or CurseForge
   (using CF_API_KEY env var for CurseForge).
2. Runs `javap -c -p -s` over all classes in the JAR (and nested JiJ JARs)
   using the same signature analyzers as JECh's `Profiler.java`.
3. Ranks search/GUI/filter candidates, cross-checks `generate.yaml`, writes the
   full raw Profiler JSON (for artifact upload) and a concise Markdown snippet
   ready to append to a GitHub Issue triage comment.

Zero external Python dependencies (Python 3 stdlib + JDK `javap` only).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
from typing import Any

USER_AGENT = "JECh-Compat-Harness/1.0 (https://github.com/Towdium/JustEnoughCharacters)"

# Match JECh Profiler.java analyzers verbatim
INVOKE_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    ("contains", re.compile(r"Method java/lang/String\.contains:\(Ljava/lang/CharSequence;\)Z")),
    ("contains", re.compile(r"Method kotlin/text/StringsKt\.contains:\(Ljava/lang/CharSequence;Ljava/lang/CharSequence;Z?\)Z")),
    ("contains", re.compile(r"Method kotlin/text/StringsKt\.contains\$default:\(Ljava/lang/CharSequence;Ljava/lang/CharSequence;ZILjava/lang/Object;\)Z")),
    ("contains", re.compile(r"Method org/apache/commons/lang3/StringUtils\.containsIgnoreCase:\(Ljava/lang/CharSequence;Ljava/lang/CharSequence;\)Z")),
    ("equals", re.compile(r"Method java/lang/String\.equals:\(Ljava/lang/Object;\)Z")),
    ("equals", re.compile(r"Method java/lang/String\.equalsIgnoreCase:\(Ljava/lang/String;\)Z")),
    ("regExp", re.compile(r"Method java/lang/String\.matches:\(Ljava/lang/String;\)Z")),
    ("regExp", re.compile(r"Method java/util/regex/Pattern\.matcher:\(Ljava/lang/CharSequence;\)Ljava/util/regex/Matcher;")),
    ("startsWith", re.compile(r"Method java/lang/String\.startsWith:\(Ljava/lang/String;I?\)Z")),
]

SUFFIX_PATTERN = re.compile(r"\bnew\b.*class (?:net/minecraft/client/searchtree/SuffixArray|net/minecraft/class_1129)\b")
LUCENE_PATTERN = re.compile(r"(?:/analysis/Analyzer|/queryparser/classic/(?:MultiField)?QueryParser)")

HIGH_SIGNAL_RE = re.compile(
    r"(search|filter|query|match|screen|gui|widget|terminal|menu|list|recipe|book|"
    r"config|catalog|browser|index|find|sort|keybind|waypoint|storage|inventory|"
    r"pipe|request|order|craft|pattern|tooltip|dropdown|suggest|autocomplete|entry)",
    re.IGNORECASE,
)
STRONG_METHOD_RE = re.compile(
    r"(search|filter|query|match|refresh|update|populate|rebuild|predicate|test|accept|check)",
    re.IGNORECASE,
)
NOISE_CLASS_RE = re.compile(
    r"(datagen|data/gen|recipe/builder|advancement|loot|worldgen|biome|structure|codec|packet|network|compat/emi|compat/jei|compat/rei)",
    re.IGNORECASE,
)
SKIP_LIB_PREFIXES = (
    "me.towdium.pinin.",
    "me.towdium.phonin.",
    "net.minecraftforge.",
    "net.neoforged.",
    "net.fabricmc.",
    "com.electronwill.nightconfig.",
    "com.google.",
    "org.apache.",
    "io.netty.",
    "it.unimi.dsi.",
    "org.slf4j.",
    "kotlin.",
    "kotlinx.",
)

CF_LOADER_TYPE = {
    "forge": 1,
    "fabric": 4,
    "quilt": 5,
    "neoforge": 6,
}


def http_get_json(url: str, headers: dict[str, str] | None = None) -> Any:
    hdrs = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    req = urllib.request.Request(url, headers=hdrs)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_file(url: str, dest: Path, headers: dict[str, str] | None = None) -> Path:
    hdrs = {"User-Agent": USER_AGENT}
    if headers:
        hdrs.update(headers)
    req = urllib.request.Request(url, headers=hdrs)
    with urllib.request.urlopen(req, timeout=60) as resp:
        dest.write_bytes(resp.read())
    return dest


def resolve_modrinth(slug: str, mc_version: str, loader: str, work_dir: Path) -> tuple[Path, dict[str, Any]]:
    params = {}
    if mc_version:
        params["game_versions"] = json.dumps([mc_version])
    if loader:
        params["loaders"] = json.dumps([loader])
    qs = urllib.parse.urlencode(params)
    url = f"https://api.modrinth.com/v2/project/{urllib.parse.quote(slug)}/version"
    if qs:
        url += f"?{qs}"
    versions = http_get_json(url)
    if not versions and loader:
        # Retry without loader filter
        url2 = f"https://api.modrinth.com/v2/project/{urllib.parse.quote(slug)}/version?game_versions={urllib.parse.quote(json.dumps([mc_version]))}"
        versions = http_get_json(url2)
    if not versions:
        raise RuntimeError(f"No Modrinth versions found for slug={slug} mc={mc_version} loader={loader}")
    ver = versions[0]
    files = ver.get("files", [])
    primary = next((f for f in files if f.get("primary")), files[0] if files else None)
    if not primary:
        raise RuntimeError(f"Modrinth version {ver.get('id')} has no files")
    filename = primary["filename"]
    jar_path = download_file(primary["url"], work_dir / filename)
    meta = {
        "source": "modrinth",
        "slug": slug,
        "version_id": ver.get("id"),
        "version_number": ver.get("version_number"),
        "filename": filename,
    }
    return jar_path, meta


def resolve_curseforge(
    slug: str | None,
    project_id: str | None,
    mc_version: str,
    loader: str,
    api_key: str,
    work_dir: Path,
) -> tuple[Path, dict[str, Any]]:
    if not api_key:
        raise RuntimeError("CF_API_KEY is not set; cannot download CurseForge mod JAR")
    hdrs = {"x-api-key": api_key}
    pid = project_id
    mod_title = slug or project_id or ""
    if not pid:
        if not slug:
            raise RuntimeError("Either curseforge slug or project_id is required")
        search_url = f"https://api.curseforge.com/v1/mods/search?gameId=432&slug={urllib.parse.quote(slug)}"
        data = http_get_json(search_url, hdrs).get("data", [])
        if not data:
            raise RuntimeError(f"CurseForge mod not found for slug={slug}")
        pid = str(data[0]["id"])
        mod_title = data[0].get("name", slug)

    def fetch_files(use_loader: bool) -> list[dict[str, Any]]:
        q = {"pageSize": "20"}
        if mc_version:
            q["gameVersion"] = mc_version
        if use_loader and loader in CF_LOADER_TYPE:
            q["modLoaderType"] = str(CF_LOADER_TYPE[loader])
        f_url = f"https://api.curseforge.com/v1/mods/{pid}/files?{urllib.parse.urlencode(q)}"
        return http_get_json(f_url, hdrs).get("data", [])

    files = fetch_files(use_loader=True)
    if not files and loader:
        files = fetch_files(use_loader=False)
    if not files:
        raise RuntimeError(f"No CurseForge files found for project_id={pid} mc={mc_version} loader={loader}")

    # Prefer release (1) -> beta (2) -> alpha (3), newest first
    files.sort(key=lambda f: (f.get("releaseType", 9), -(f.get("id", 0))))
    chosen = files[0]
    file_id = int(chosen["id"])
    filename = chosen["fileName"]
    dl_url = chosen.get("downloadUrl")
    if not dl_url:
        dl_url = f"https://edge.forgecdn.net/files/{file_id // 1000}/{file_id % 1000}/{urllib.parse.quote(filename)}"
    jar_path = download_file(dl_url, work_dir / filename)
    meta = {
        "source": "curseforge",
        "slug": slug or "",
        "project_id": pid,
        "mod_title": mod_title,
        "file_id": file_id,
        "filename": filename,
    }
    return jar_path, meta


def find_javap() -> str:
    candidates: list[str] = []
    java_home = os.environ.get("JAVA_HOME", "").strip()
    if java_home:
        candidates.append(os.path.join(java_home, "bin", "javap"))
    found = shutil.which("javap")
    if found:
        candidates.append(found)
    candidates.extend(
        [
            "/Library/Java/JavaVirtualMachines/graalvm-21.jdk/Contents/Home/bin/javap",
            "/usr/bin/javap",
        ]
    )
    for candidate in candidates:
        if os.path.isfile(candidate):
            res = subprocess.run([candidate, "-version"], capture_output=True, text=True, check=False)
            if res.returncode == 0:
                return candidate
    raise RuntimeError("Working javap binary not found")


def parse_javap_output(
    stdout: str,
    buckets: dict[str, set[str]],
    lucene_hits: set[str],
) -> None:
    current_class: str | None = None
    current_method: str | None = None
    current_desc: str | None = None
    in_code = False

    class_re = re.compile(
        r"^(?:public |protected |private |abstract |final |static |strictfp )*(?:class|interface|enum|record)\s+([^\s<{]+)"
    )
    method_re = re.compile(r"^\s{2}(?!descriptor:|Code:|flags:|LineNumberTable|LocalVariableTable|StackMapTable|Exceptions:|Signature:)(.+?)\((.*)\)(?:\s+throws\s+.*)?;?\s*$")
    desc_re = re.compile(r"^\s+descriptor:\s+(\S+)")

    for line in stdout.splitlines():
        if line.startswith("Compiled from "):
            current_class = None
            current_method = None
            current_desc = None
            in_code = False
            continue

        if not line.startswith(" "):
            cm = class_re.match(line)
            if cm:
                current_class = cm.group(1)
                current_method = None
                current_desc = None
                in_code = False
            continue

        if current_class is None:
            continue

        if line.startswith("    Code:"):
            in_code = True
            continue

        if not in_code:
            dm = desc_re.match(line)
            if dm and current_method is not None and current_desc is None:
                current_desc = dm.group(1)
                continue
            # static initializer
            if line.strip() == "static {};":
                current_method = "<clinit>"
                current_desc = None
                continue
            mm = method_re.match(line)
            if mm:
                header = mm.group(1).strip()
                # Last whitespace-separated token is method name (or class name for constructor)
                m_name = header.split()[-1]
                if m_name == current_class or m_name == current_class.split(".")[-1]:
                    m_name = "<init>"
                current_method = m_name
                current_desc = None
                continue
        else:
            # Exiting Code block when encountering next member at 2-space indent
            if len(line) >= 3 and line.startswith("  ") and not line.startswith("   "):
                in_code = False
                current_method = None
                current_desc = None
                if line.strip() == "static {};":
                    current_method = "<clinit>"
                    continue
                mm = method_re.match(line)
                if mm:
                    header = mm.group(1).strip()
                    m_name = header.split()[-1]
                    if m_name == current_class or m_name == current_class.split(".")[-1]:
                        m_name = "<init>"
                    current_method = m_name
                continue

            if current_method and current_desc:
                sig = f"{current_class}:{current_method}{current_desc}"
                for category, pat in INVOKE_PATTERNS:
                    if pat.search(line):
                        buckets[category].add(sig)
                if SUFFIX_PATTERN.search(line):
                    buckets["suffix"].add(sig)
                if LUCENE_PATTERN.search(line):
                    lucene_hits.add(sig)


def scan_jar_with_javap(jar_path: Path, javap_bin: str, work_dir: Path) -> tuple[dict[str, list[str]], list[str]]:
    buckets: dict[str, set[str]] = {
        "contains": set(),
        "equals": set(),
        "regExp": set(),
        "startsWith": set(),
        "suffix": set(),
    }
    lucene_hits: set[str] = set()

    def scan_one(jar: Path) -> None:
        with zipfile.ZipFile(jar) as zf:
            classes = [
                n[:-6].replace("/", ".")
                for n in zf.namelist()
                if n.endswith(".class")
                and not n.startswith("META-INF/")
                and not n.endswith("module-info.class")
                and not n.endswith("package-info.class")
            ]
            nested_jars = [
                n for n in zf.namelist()
                if n.endswith(".jar") and n.startswith("META-INF/jars/")
            ]

            batch_size = 200
            for i in range(0, len(classes), batch_size):
                batch = classes[i : i + batch_size]
                res = subprocess.run(
                    [javap_bin, "-cp", str(jar), "-c", "-p", "-s", *batch],
                    capture_output=True,
                    text=True,
                    check=False,
                )
                if res.stdout:
                    parse_javap_output(res.stdout, buckets, lucene_hits)

            for nj in nested_jars:
                nested_out = work_dir / f"nested_{Path(nj).name}"
                nested_out.write_bytes(zf.read(nj))
                try:
                    scan_one(nested_out)
                except Exception:
                    pass

    scan_one(jar_path)
    return ({k: sorted(v) for k, v in buckets.items()}, sorted(lucene_hits))


def score_signature(category: str, sig: str) -> int:
    cls_part, _, method_part = sig.partition(":")
    method_name = method_part.split("(")[0]
    score = 0

    if category in ("contains", "regExp", "startsWith", "suffix"):
        score += 30
    elif category == "equals":
        score += 5

    if HIGH_SIGNAL_RE.search(cls_part):
        score += 35
    if STRONG_METHOD_RE.search(method_name):
        score += 30
    if HIGH_SIGNAL_RE.search(method_name):
        score += 15
    if "Ljava/lang/String;" in method_part:
        score += 10
    if method_part.endswith(")Z"):
        score += 10
    if "lambda$" in method_name and STRONG_METHOD_RE.search(method_name):
        score += 10

    if NOISE_CLASS_RE.search(cls_part):
        score -= 35
    if method_name in ("<clinit>", "toString", "hashCode") or method_part == "equals(Ljava/lang/Object;)Z":
        score -= 50
    return score


def load_existing_sigs(generate_yaml: Path | None) -> set[str]:
    if not generate_yaml or not generate_yaml.is_file():
        return set()
    existing = set()
    for line in generate_yaml.read_text(encoding="utf-8", errors="replace").splitlines():
        m = re.search(r"""['"]([^'"]+:[^'"]+\([^)]*\)[^'"]*)['"]""", line)
        if m:
            existing.add(m.group(1))
    return existing


def render_profiler_markdown(report: dict[str, Any], issue_number: str = "") -> str:
    meta = report.get("mod", {})
    lines = ["", "#### 自动字节码 Profiler 候选分析（仅供参考）"]
    src_desc = meta.get("filename") or "unknown"
    source = meta.get("source")
    coord = ""
    if source == "curseforge" and meta.get("project_id"):
        coord = f"（CurseForge `{meta['project_id']}:{meta.get('file_id')}`）"
    elif source == "modrinth" and meta.get("version_id"):
        slug = meta.get("slug")
        coord = f"（Modrinth `{slug}` / `{meta['version_id']}`）" if slug else f"（Modrinth `{meta['version_id']}`）"
    elif source == "local":
        coord = "（本地文件）"
    lines.append(f"- **已扫描 JAR**：`{src_desc}`{coord}")

    counts = {k: len(v) for k, v in report.get("raw", {}).items()}
    lines.append(
        "- **原始命中统计**："
        + ", ".join(f"`{k}`={counts.get(k, 0)}" for k in ("contains", "startsWith", "regExp", "suffix", "equals"))
        + (f", `lucene`={len(report.get('lucene', []))}" if report.get("lucene") else "")
    )

    ranked: dict[str, list[dict[str, Any]]] = report.get("ranked_candidates", {})
    any_candidate = any(ranked.get(k) for k in ("contains", "startsWith", "regExp", "suffix", "equals")) or bool(report.get("lucene"))
    if not any_candidate:
        lines.append("- 未发现高置信度搜索/过滤相关方法（可能使用自定义搜索或需进入游戏 `/jech profile` 排查）。")
    else:
        lines.append("")
        lines.append("以下高相关性候选可直接参考写入 `generate.yaml`（需人工确认是否为实际搜索逻辑）：")
        lines.append("```yaml")
        for cat in ("contains", "startsWith", "regExp", "suffix", "equals"):
            items = ranked.get(cat, [])
            if not items:
                continue
            lines.append(f'"{cat}": [')
            for item in items:
                tag = " # [已存在于 generate.yaml]" if item.get("already_in_generate_yaml") else ""
                lines.append(f'  "{item["signature"]}",{tag}')
            lines.append("]")
        lines.append("```")

        if report.get("lucene"):
            lines.append("- **检测到 Lucene 引用**：")
            for sig in report["lucene"][:8]:
                lines.append(f"  - `{sig}`")

    if issue_number:
        lines.append(f"\n> 完整原始 Profiler JSON 已上传至本 Workflow 的 Actions Artifact：`profiler-report-issue-{issue_number}`。")
    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Download and profile a Minecraft mod JAR for JECh search hooks.")
    parser.add_argument("--jar", default="", help="Local path to mod JAR (skips download)")
    parser.add_argument("--modrinth-slug", default="", help="Modrinth project slug")
    parser.add_argument("--curseforge-slug", default="", help="CurseForge mod slug")
    parser.add_argument("--curseforge-id", default="", help="CurseForge project ID")
    parser.add_argument("--mc-version", default="1.21.1", help="Target Minecraft version")
    parser.add_argument("--loader", default="neoforge", help="Target mod loader (neoforge/fabric/forge)")
    parser.add_argument("--generate-yaml", default="", help="Optional path to JECh generate.yaml")
    parser.add_argument("--issue-number", default="", help="Optional GitHub Issue number for artifact hint")
    parser.add_argument("--max-per-category", type=int, default=8, help="Max ranked candidates per category in Markdown")
    parser.add_argument("--json-out", default="", help="Output path for full Profiler JSON report")
    parser.add_argument("--markdown-out", default="", help="Output path for Markdown summary")
    args = parser.parse_args()

    with tempfile.TemporaryDirectory(prefix="jech_profiler_") as tmp:
        work_dir = Path(tmp)
        if args.jar:
            jar_path = Path(args.jar)
            meta = {"source": "local", "filename": jar_path.name}
        elif args.modrinth_slug:
            jar_path, meta = resolve_modrinth(args.modrinth_slug, args.mc_version, args.loader, work_dir)
        elif args.curseforge_slug or args.curseforge_id:
            api_key = os.environ.get("CF_API_KEY", "").strip()
            jar_path, meta = resolve_curseforge(
                args.curseforge_slug or None,
                args.curseforge_id or None,
                args.mc_version,
                args.loader,
                api_key,
                work_dir,
            )
        else:
            print("ERROR: Provide --jar, --modrinth-slug, --curseforge-slug, or --curseforge-id", file=sys.stderr)
            return 2

        javap_bin = find_javap()
        raw_buckets, lucene_hits = scan_jar_with_javap(jar_path, javap_bin, work_dir)
        existing_sigs = load_existing_sigs(Path(args.generate_yaml)) if args.generate_yaml else set()

        ranked: dict[str, list[dict[str, Any]]] = {}
        for cat, sigs in raw_buckets.items():
            scored = []
            for sig in sigs:
                if sig.startswith(SKIP_LIB_PREFIXES):
                    continue
                sc = score_signature(cat, sig)
                # Keep higher threshold for noisy `equals`
                min_score = 45 if cat == "equals" else 40
                if sc >= min_score:
                    scored.append(
                        {
                            "signature": sig,
                            "score": sc,
                            "already_in_generate_yaml": sig in existing_sigs,
                        }
                    )
            scored.sort(key=lambda x: (-x["score"], x["signature"]))
            ranked[cat] = scored[: args.max_per_category]

        report = {
            "mod": meta,
            "mc_version": args.mc_version,
            "loader": args.loader,
            "raw": raw_buckets,
            "lucene": lucene_hits,
            "ranked_candidates": ranked,
        }
        md = render_profiler_markdown(report, issue_number=args.issue_number)

        if args.json_out:
            Path(args.json_out).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        if args.markdown_out:
            Path(args.markdown_out).write_text(md, encoding="utf-8")

        print(md)
    return 0


if __name__ == "__main__":
    sys.exit(main())
