#!/usr/bin/env python3
"""
Scans a GitHub Mod Compatibility Issue body against:
  1. JECh generate.yaml (existing hook signatures)
  2. jech-compat-harness suites/ (existing NeoForge & Fabric compat suites)

Outputs a structured JSON summary and a Markdown triage comment suitable for
GitHub Actions (`GITHUB_OUTPUT` / `gh issue comment`).
Zero external dependencies (Python 3 stdlib only).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path
from typing import Any


def parse_issue_form(body: str) -> dict[str, str]:
    """Parse GitHub YAML Issue Form markdown (`### Heading\\n\\nValue`)."""
    sections: dict[str, str] = {}
    current_key: str | None = None
    buf: list[str] = []

    for line in body.splitlines():
        m = re.match(r"^###\s+(.+?)\s*$", line)
        if m:
            if current_key is not None:
                sections[current_key] = "\n".join(buf).strip()
            current_key = m.group(1).strip()
            buf = []
        elif current_key is not None:
            buf.append(line)

    if current_key is not None:
        sections[current_key] = "\n".join(buf).strip()
    return sections


def normalize_token(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "", text.lower())


def extract_mod_identifiers(text: str) -> dict[str, list[str]]:
    modrinth_slugs = re.findall(
        r"https?://(?:www\.)?modrinth\.com/(?:mod|plugin|datapack)/([A-Za-z0-9_-]+)",
        text,
        re.IGNORECASE,
    )
    cf_slugs = re.findall(
        r"https?://(?:www\.)?curseforge\.com/minecraft/mc-mods/([A-Za-z0-9_-]+)",
        text,
        re.IGNORECASE,
    )
    cf_ids = re.findall(r"(?:project[_\s-]?id|cf[_\s-]?id)\s*[:=#]?\s*(\d{5,9})", text, re.IGNORECASE)
    return {
        "modrinth_slugs": sorted(set(s.lower() for s in modrinth_slugs)),
        "curseforge_slugs": sorted(set(s.lower() for s in cf_slugs)),
        "curseforge_ids": sorted(set(cf_ids)),
    }


def detect_loaders(text: str, sections: dict[str, str] | None = None) -> list[str]:
    loaders: list[str] = []
    if sections:
        for key, val in sections.items():
            if "loader" in key.lower():
                for line in val.splitlines():
                    if re.search(r"-\s*\[[xX]\]", line):
                        low = line.lower()
                        if "neoforge" in low and "neoforge" not in loaders:
                            loaders.append("neoforge")
                        elif "fabric" in low and "fabric" not in loaders:
                            loaders.append("fabric")
                        elif re.search(r"\bforge\b", low) and "forge" not in loaders:
                            loaders.append("forge")
                if loaders:
                    return loaders
    lower = text.lower()
    if re.search(r"\bneoforge\b", lower):
        loaders.append("neoforge")
    if re.search(r"\bfabric\b", lower):
        loaders.append("fabric")
    if re.search(r"\bforge\b", lower) and "neoforge" not in loaders:
        loaders.append("forge")
    return loaders


def detect_mc_versions(text: str) -> list[str]:
    return sorted(set(re.findall(r"\b1\.(?:1[6-9]|2[0-9])(?:\.\d+)?\b", text)))


def index_suites(suites_dir: Path) -> list[dict[str, Any]]:
    records: list[dict[str, Any]] = []
    if not suites_dir.is_dir():
        return records

    for path in sorted(suites_dir.rglob("*.yaml")):
        rel_path = path.relative_to(suites_dir)
        if "scenes" in rel_path.parts:
            continue
        rel = rel_path.as_posix()
        content = path.read_text(encoding="utf-8", errors="replace")
        suite_id = path.stem
        m_id = re.search(r"^id:\s*(\S+)", content, re.MULTILINE)
        if m_id:
            suite_id = m_id.group(1).strip("'\"")
        m_mc = re.search(r"^mc_version:\s*(\S+)", content, re.MULTILINE)
        mc_version = m_mc.group(1).strip("'\"") if m_mc else "1.21.1"
        m_loader = re.search(r"^loader:\s*(\S+)", content, re.MULTILINE)
        loader = m_loader.group(1).strip("'\"") if m_loader else ("fabric" if "/fabric/" in f"/{rel}" else ("forge" if "/forge/" in f"/{rel}" else "neoforge"))
        m_status = re.search(r"^status:\s*(\S+)", content, re.MULTILINE)
        status = m_status.group(1).strip("'\"") if m_status else "active"

        slugs = [s.strip("'\"") for s in re.findall(r"^\s+slug:\s*(\S+)", content, re.MULTILINE)]
        project_ids = re.findall(r"^\s+project_id:\s*(\d+)", content, re.MULTILINE)
        names = [n.strip("'\"") for n in re.findall(r"^\s+name:\s*(\S+)", content, re.MULTILINE)]
        records.append(
            {
                "id": suite_id,
                "path": f"suites/{rel}",
                "mc_version": mc_version,
                "loader": loader,
                "status": status,
                "slugs": [s.lower() for s in slugs],
                "project_ids": project_ids,
                "names": [n.lower() for n in names if n.lower() != "jecharacters"],
                "content_lower": content.lower(),
            }
        )
    return records


def match_suites(
    records: list[dict[str, Any]],
    mod_name: str,
    ids: dict[str, list[str]],
    loaders: list[str],
) -> list[dict[str, Any]]:
    matched: list[dict[str, Any]] = []
    norm_name = normalize_token(mod_name)
    target_slugs = set(ids["modrinth_slugs"] + ids["curseforge_slugs"])
    target_cf_ids = set(ids["curseforge_ids"])

    for rec in records:
        reasons: list[str] = []
        if target_slugs & set(rec["slugs"]):
            reasons.append("modrinth_slug")
        if target_cf_ids & set(rec["project_ids"]):
            reasons.append("curseforge_project_id")
        if target_slugs & set(rec["names"]):
            reasons.append("mod_name_slug")
        if norm_name and len(norm_name) >= 3:
            if norm_name == normalize_token(rec["id"]):
                reasons.append("suite_id")
            elif any(norm_name == normalize_token(n) for n in rec["names"]):
                reasons.append("mod_name")
        if reasons:
            if not loaders or rec["loader"] in loaders:
                matched.append({**{k: v for k, v in rec.items() if k != "content_lower"}, "match_reasons": reasons})
    return matched


def scan_generate_yaml(generate_yaml: Path, mod_name: str, ids: dict[str, list[str]]) -> list[str]:
    if not generate_yaml.is_file():
        return []
    tokens = set()
    if mod_name and len(mod_name.strip()) >= 3:
        tokens.add(mod_name.strip().lower())
        tokens.add(normalize_token(mod_name))
    for s in ids["modrinth_slugs"] + ids["curseforge_slugs"]:
        if len(s) >= 3:
            tokens.add(s.lower())
            tokens.add(normalize_token(s))

    hits: list[str] = []
    for lineno, line in enumerate(generate_yaml.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        low = stripped.lower()
        norm_low = normalize_token(stripped)
        if any((t in low or (len(t) >= 4 and t in norm_low)) for t in tokens):
            hits.append(f"L{lineno}: `{stripped}`")
            if len(hits) >= 8:
                break
    return hits


def render_comment(result: dict[str, Any]) -> str:
    lines = ["### JECh 兼容性自动扫描结果", ""]
    lines.append(f"- **识别模组名**：`{result['mod_name'] or '未识别'}`")
    if result["mc_versions"]:
        lines.append(f"- **MC 版本**：{', '.join(f'`{v}`' for v in result['mc_versions'])}")
    if result["loaders"]:
        lines.append(f"- **Loader**：{', '.join(f'`{l}`' for l in result['loaders'])}")

    ids = result["identifiers"]
    if ids["modrinth_slugs"] or ids["curseforge_slugs"] or ids["curseforge_ids"]:
        id_parts = []
        if ids["modrinth_slugs"]:
            id_parts.append("Modrinth: " + ", ".join(f"`{s}`" for s in ids["modrinth_slugs"]))
        if ids["curseforge_slugs"]:
            id_parts.append("CurseForge: " + ", ".join(f"`{s}`" for s in ids["curseforge_slugs"]))
        if ids["curseforge_ids"]:
            id_parts.append("CF Project ID: " + ", ".join(f"`{i}`" for i in ids["curseforge_ids"]))
        lines.append(f"- **平台标识**：{' | '.join(id_parts)}")

    lines.append("")
    if result["matched_suites"]:
        lines.append("#### 已有兼容性测试套件")
        for s in result["matched_suites"]:
            lines.append(f"- `{s['path']}` (`loader={s['loader']}`, `status={s['status']}`, 命中: `{','.join(s['match_reasons'])}`)")
        lines.append("")
        lines.append("可通过 `workflow_dispatch` 触发 `compat-reusable.yml` 对上述用例重新测试。")
    else:
        lines.append("#### 已有兼容性测试套件")
        lines.append("- 未在 `compat-harness` 的 `suites/` 中找到匹配套件（已标记 `needs-suite`）。")

    lines.append("")
    if result["generate_yaml_hits"]:
        lines.append("#### `generate.yaml` 已有相关签名")
        for h in result["generate_yaml_hits"]:
            lines.append(f"- {h}")
    else:
        lines.append("#### `generate.yaml` 已有相关签名")
        lines.append("- 未检索到现成签名条目，可能需要分析该模组搜索类并新增 Hook / Transformer。")

    return "\n".join(lines) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Scan a JECh mod compatibility issue.")
    parser.add_argument("--title", default="", help="GitHub issue title")
    parser.add_argument("--body", default="", help="GitHub issue body markdown")
    parser.add_argument("--body-file", default="", help="Optional path to file containing issue body")
    parser.add_argument("--suites-dir", default="suites", help="Path to compat harness suites/ directory")
    parser.add_argument("--generate-yaml", default="", help="Optional path to JECh generate.yaml")
    parser.add_argument("--json-out", default="", help="Optional output path for JSON result")
    parser.add_argument("--markdown-out", default="", help="Optional output path for Markdown comment")
    args = parser.parse_args()

    body = args.body
    if args.body_file:
        body = Path(args.body_file).read_text(encoding="utf-8")

    sections = parse_issue_form(body)
    mod_name = ""
    for key, val in sections.items():
        if any(k in key.lower() for k in ("mod name", "模组名称", "mod 名称")):
            mod_name = val.splitlines()[0].strip() if val else ""
            break
    if not mod_name and args.title:
        mod_name = re.sub(r"^\[(?:compat|mod|适配)[^\]]*\]\s*", "", args.title, flags=re.IGNORECASE).strip()

    full_text = f"{args.title}\n{body}"
    ids = extract_mod_identifiers(full_text)
    loaders = detect_loaders(full_text, sections)
    mc_versions = detect_mc_versions(full_text)

    records = index_suites(Path(args.suites_dir))
    matched_suites = match_suites(records, mod_name, ids, loaders)
    gen_hits = scan_generate_yaml(Path(args.generate_yaml), mod_name, ids) if args.generate_yaml else []

    labels = ["compat-request"]
    for l in loaders:
        labels.append(f"loader:{l}")
    for v in mc_versions[:2]:
        labels.append(f"mc:{v}")
    labels.append("has-suite" if matched_suites else "needs-suite")

    result = {
        "mod_name": mod_name,
        "mc_versions": mc_versions,
        "loaders": loaders,
        "identifiers": ids,
        "matched_suites": matched_suites,
        "generate_yaml_hits": gen_hits,
        "labels": labels,
        "runnable_suites": [s["path"] for s in matched_suites if s["status"] != "incompatible"],
    }
    comment = render_comment(result)

    if args.json_out:
        Path(args.json_out).write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    if args.markdown_out:
        Path(args.markdown_out).write_text(comment, encoding="utf-8")

    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
