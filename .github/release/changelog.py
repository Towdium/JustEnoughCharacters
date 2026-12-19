#!/usr/bin/env python3
"""Hybrid cross-branch Changelog generator for JustEnoughCharacters.

Combines optional pinned manual highlights with automated, cross-branch deduplicated
Conventional Commits logs from multiple-version, 1.21.1, and 1.21.9+.
"""

import argparse
import json
import re
import subprocess
import sys
from collections import OrderedDict
from pathlib import Path
from typing import Dict, List, Optional, Tuple


CONVENTIONAL_RE = re.compile(
    r"^(?P<type>[a-zA-Z]+)(?:\((?P<scope>[^)]+)\))?(?P<breaking>!)?:\s*(?P<desc>.+)$"
)
ISSUE_RE = re.compile(r"(?<![/\w])#(\d+)\b")
IGNORE_PATTERNS = [
    re.compile(r"^chore:\s*bump version\b", re.IGNORECASE),
    re.compile(r"^chore:\s*auto-update mod compatibility matrix\b", re.IGNORECASE),
    re.compile(r"^merge\s+(pull request|branch|remote-tracking)\b", re.IGNORECASE),
    re.compile(r"^ci:\s*remove branch-level\b", re.IGNORECASE),
]

CATEGORY_ORDER = [
    ("feat", "Features"),
    ("fix", "Bug Fixes"),
    ("compat", "Mod Compatibility"),
    ("refactor", "Architecture & Refactoring"),
    ("perf", "Performance"),
    ("other", "Other Changes"),
]


def git_out(repo: Path, args: List[str]) -> str:
    return subprocess.check_output(["git", "-C", str(repo)] + args, text=True, stderr=subprocess.DEVNULL).strip()


def find_prev_tag(repo: Path, tag_suffix: str, current_version: str) -> Optional[str]:
    pattern = f"v*-{tag_suffix}"
    exclude = f"v{current_version}-{tag_suffix}"
    try:
        out = git_out(repo, ["tag", "--merged", "HEAD", "--list", pattern, "--sort=-version:refname"])
    except subprocess.CalledProcessError:
        return None
    for line in out.splitlines():
        tag = line.strip()
        if tag and tag != exclude:
            return tag
    return None


def collect_commits(repo: Path, since_ref: Optional[str], default_limit: int) -> Tuple[Optional[str], str, List[Dict[str, str]]]:
    head_sha = git_out(repo, ["rev-parse", "--short", "HEAD"])
    rev_spec = f"{since_ref}..HEAD" if since_ref else f"-n{default_limit}"
    fmt = "%H%x1f%h%x1f%s%x1f%an"
    cmd = ["log", "--no-merges", f"--pretty=format:{fmt}"]
    if since_ref:
        cmd.append(rev_spec)
    else:
        cmd.extend(["-n", str(default_limit), "HEAD"])
    try:
        raw = git_out(repo, cmd)
    except subprocess.CalledProcessError:
        raw = ""

    commits: List[Dict[str, str]] = []
    for row in raw.splitlines():
        parts = row.split("\x1f")
        if len(parts) < 4:
            continue
        full_sha, short_sha, subject, author = parts[0], parts[1], parts[2].strip(), parts[3].strip()
        if any(p.search(subject) for p in IGNORE_PATTERNS):
            continue
        commits.append({
            "sha": full_sha,
            "short": short_sha,
            "subject": subject,
            "author": author,
        })
    return since_ref, head_sha, commits


def classify_commit(subject: str) -> Tuple[str, str, str]:
    m = CONVENTIONAL_RE.match(subject)
    if not m:
        return "other", "", subject
    ctype = m.group("type").lower()
    scope = (m.group("scope") or "").strip()
    desc = m.group("desc").strip()
    if scope.lower() == "compat" and ctype in ("feat", "fix"):
        # Keep compat features/fixes visible under their primary type, or compat if scope-only
        pass
    if ctype not in ("feat", "fix", "perf", "refactor"):
        if ctype in ("docs", "build", "ci", "test", "style", "chore"):
            return "other", scope, desc
        return "other", scope, desc
    return ctype, scope, desc


def normalize_dedup_key(ctype: str, scope: str, desc: str) -> str:
    s = desc.lower()
    # Strip loader/version qualifiers so identical cross-branch features collapse cleanly
    s = re.sub(r"\s+for\s+(fabric|forge|neoforge)[^,]*", "", s)
    s = re.sub(r"\b(fml\s*\d+|1\.\d+(?:\.\d+)?(?:\s*-\s*1\.\d+(?:\.\d+)?)?|26\.\d+(?:\.\d+)?)\b", "", s)
    s = re.sub(r"\bnative\s+(?:neo)?forge\s*(?:mod|forge)?configspec\b", "native configspec", s)
    s = re.sub(r"\b(cross-version\s+)?oreui\s+config\s+(screen|gui)\b", "oreui config gui", s)
    s = re.sub(r"[^a-z0-9]+", " ", s).strip()
    return f"{ctype}|{scope.lower()}|{s}"


def linkify(text: str, github_repo: str) -> str:
    return ISSUE_RE.sub(rf"[#\1](https://github.com/{github_repo}/issues/\1)", text)


def format_bullet(scope: str, desc: str, refs: List[Tuple[str, str]], github_repo: str) -> str:
    prefix = f"**{scope}**: " if scope else ""
    linked_desc = linkify(desc, github_repo)
    sha_links = ", ".join(
        f"[`{short}`](https://github.com/{github_repo}/commit/{full})"
        for full, short in refs[:3]
    )
    return f"- {prefix}{linked_desc} ({sha_links})"


def render_category_sections(items: List[Dict[str, object]], github_repo: str) -> str:
    grouped: Dict[str, List[Dict[str, object]]] = OrderedDict((k, []) for k, _ in CATEGORY_ORDER)
    for item in items:
        cat = str(item["category"])
        grouped.setdefault(cat, []).append(item)

    blocks: List[str] = []
    for cat_key, cat_title in CATEGORY_ORDER:
        entries = grouped.get(cat_key, [])
        if not entries:
            continue
        lines = [f"### {cat_title}"]
        for e in entries:
            lines.append(format_bullet(str(e["scope"]), str(e["desc"]), e["refs"], github_repo))
        blocks.append("\n".join(lines))
    return "\n\n".join(blocks)


def render_artifact_table(manifest: Dict[str, object]) -> str:
    artifacts = manifest.get("artifacts", [])
    if not artifacts:
        return ""
    rows = [
        "## Artifacts & Checksums",
        "",
        "| Target | Loader | Minecraft | File | SHA-256 (prefix) |",
        "| :--- | :--- | :--- | :--- | :--- |",
    ]
    for a in artifacts:
        gv = a["game_versions"]
        mc_range = gv[0] if len(gv) == 1 else f"{gv[0]}–{gv[-1]}"
        rows.append(
            f"| `{a['id']}` | {a['loader']} | {mc_range} | `{a['filename']}` | `{a['sha256'][:12]}` |"
        )
    return "\n".join(rows)


def main() -> int:
    ap = argparse.ArgumentParser(description="Generate hybrid multi-branch changelogs for JECH.")
    ap.add_argument("--targets", required=True, help="Path to targets.json")
    ap.add_argument("--version", required=True, help="Release version (e.g. 5.1.0)")
    ap.add_argument("--repo-dir", action="append", default=[], help="Mapping line=path (repeatable)")
    ap.add_argument("--since", action="append", default=[], help="Optional override line=git_ref (repeatable)")
    ap.add_argument("--default-limit", type=int, default=12, help="Max commits per branch when no prior tag exists")
    ap.add_argument("--highlights", default="", help="Optional inline release highlights Markdown")
    ap.add_argument("--highlights-file", default="", help="Optional file containing release highlights Markdown")
    ap.add_argument("--manifest", default="", help="Optional release-manifest.json for artifact table")
    ap.add_argument("--out-dir", required=True, help="Output directory for generated changelog Markdown files")
    args = ap.parse_args()

    cfg = json.loads(Path(args.targets).read_text(encoding="utf-8"))
    github_repo = cfg["project"]["github_repo"]
    lines_cfg = cfg["lines"]

    repo_dirs: Dict[str, Path] = {}
    for entry in args.repo_dir:
        k, v = entry.split("=", 1)
        repo_dirs[k.strip()] = Path(v.strip())

    since_overrides: Dict[str, str] = {}
    for entry in args.since:
        k, v = entry.split("=", 1)
        if v.strip():
            since_overrides[k.strip()] = v.strip()

    highlights_parts: List[str] = []
    if args.highlights_file and Path(args.highlights_file).is_file():
        txt = Path(args.highlights_file).read_text(encoding="utf-8").strip()
        if txt:
            highlights_parts.append(txt)
    if args.highlights.strip():
        highlights_parts.append(args.highlights.strip().replace("\\n", "\n"))
    highlights_md = "\n\n".join(highlights_parts)

    per_line_raw: Dict[str, List[Dict[str, str]]] = OrderedDict()
    compare_info: Dict[str, Tuple[Optional[str], str]] = OrderedDict()

    for line_key, line_meta in lines_cfg.items():
        if line_key not in repo_dirs:
            continue
        repo = repo_dirs[line_key]
        since_ref = since_overrides.get(line_key) or find_prev_tag(repo, line_meta["tag_suffix"], args.version)
        since_used, head_sha, commits = collect_commits(repo, since_ref, args.default_limit)
        per_line_raw[line_key] = commits
        compare_info[line_key] = (since_used, head_sha)

    # Deduplicate cross-branch commits when >= 2 lines are participating
    key_to_lines: Dict[str, List[str]] = OrderedDict()
    key_to_item: Dict[str, Dict[str, object]] = {}

    for line_key, commits in per_line_raw.items():
        for c in commits:
            cat, scope, desc = classify_commit(c["subject"])
            dkey = normalize_dedup_key(cat, scope, desc)
            if dkey not in key_to_lines:
                key_to_lines[dkey] = []
                key_to_item[dkey] = {
                    "category": cat,
                    "scope": scope,
                    "desc": desc,
                    "refs": [],
                }
            if line_key not in key_to_lines[dkey]:
                key_to_lines[dkey].append(line_key)
            key_to_item[dkey]["refs"].append((c["sha"], c["short"]))

    shared_items: List[Dict[str, object]] = []
    line_only_items: Dict[str, List[Dict[str, object]]] = {k: [] for k in per_line_raw}

    multi_line = len(per_line_raw) > 1
    for dkey, present_lines in key_to_lines.items():
        item = key_to_item[dkey]
        if multi_line and len(present_lines) >= 2:
            shared_items.append(item)
        else:
            for lk in present_lines:
                line_only_items[lk].append(item)

    # Build full GitHub Release changelog
    gh_sections: List[str] = [f"# JustEnoughCharacters {args.version}"]
    if highlights_md:
        gh_sections.append("## Highlights\n\n" + linkify(highlights_md, github_repo))

    if shared_items:
        gh_sections.append("## All Versions\n\n" + render_category_sections(shared_items, github_repo))

    for line_key in per_line_raw:
        items = line_only_items[line_key]
        if not items:
            continue
        title = lines_cfg[line_key]["display_name"]
        gh_sections.append(f"## {title}\n\n" + render_category_sections(items, github_repo))

    if not shared_items and all(not v for v in line_only_items.values()):
        gh_sections.append("_Maintenance release with no user-facing commit entries since the previous tag._")

    if args.manifest and Path(args.manifest).is_file():
        manifest = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
        table = render_artifact_table(manifest)
        if table:
            gh_sections.append(table)

    compare_lines: List[str] = []
    for line_key, (since_ref, head_sha) in compare_info.items():
        title = lines_cfg[line_key]["display_name"]
        if since_ref:
            compare_lines.append(
                f"- **{title}**: [`{since_ref}...{head_sha}`](https://github.com/{github_repo}/compare/{since_ref}...{head_sha})"
            )
        else:
            compare_lines.append(
                f"- **{title}**: [`{head_sha}`](https://github.com/{github_repo}/commits/{head_sha})"
            )
    if compare_lines:
        gh_sections.append("## Full Changelog\n\n" + "\n".join(compare_lines))

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    gh_md = "\n\n".join(gh_sections).strip() + "\n"
    (out_dir / "changelog-github.md").write_text(gh_md, encoding="utf-8")

    # Build concise per-line changelogs for Modrinth & CurseForge
    for line_key in per_line_raw:
        title = lines_cfg[line_key]["display_name"]
        parts: List[str] = [f"## JustEnoughCharacters {args.version} — {title}"]
        if highlights_md:
            parts.append(linkify(highlights_md, github_repo))
        combined = list(shared_items) + list(line_only_items[line_key])
        if combined:
            parts.append(render_category_sections(combined, github_repo))
        else:
            parts.append("_Maintenance release._")
        since_ref, head_sha = compare_info[line_key]
        if since_ref:
            parts.append(f"**Full Changelog**: https://github.com/{github_repo}/compare/{since_ref}...{head_sha}")
        line_md = "\n\n".join(parts).strip() + "\n"
        (out_dir / f"changelog-line-{line_key}.md").write_text(line_md, encoding="utf-8")

    print(f"Generated GitHub changelog + {len(per_line_raw)} per-line changelog(s) in {out_dir}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
