#!/usr/bin/env python3
"""Parse GitHub Issue Forms, /jech-probe comments, or workflow_dispatch inputs,
and fetch multi-host probe reports (paste.rs, dpaste.org, mclo.gs, Gist, GitHub attachments)
for JECh self-service compat probe CI.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
import urllib.request
from pathlib import Path

REPORT_START = "<!-- JECH_PROBE_REPORT_START -->"
REPORT_END = "<!-- JECH_PROBE_REPORT_END -->"
B64_START = "JECH_PROBE_B64_START"
B64_END = "JECH_PROBE_B64_END"
USER_AGENT = "jech-compat-probe/0.2 (github:Towdium/JustEnoughCharacters)"


def parse_issue_form(body: str) -> dict[str, str]:
    """Parse GitHub Issue Form markdown (`### Heading\\n\\nValue`)."""
    sections: dict[str, str] = {}
    current_heading = None
    buf: list[str] = []

    def flush():
        if current_heading is not None:
            val = "\n".join(buf).strip()
            if val.lower() in ("_no response_", "no response", "none", "n/a"):
                val = ""
            sections[current_heading.lower()] = val

    for line in (body or "").splitlines():
        if line.startswith("### "):
            flush()
            current_heading = line[4:].strip()
            buf = []
        else:
            buf.append(line)
    flush()

    def pick(*needles: str) -> str:
        for heading, val in sections.items():
            for n in needles:
                if n in heading:
                    return val
        return ""

    mod_source = pick("mod link", "slug", "模组链接")
    loader = pick("mod loader", "loader", "加载器").lower()
    mc_version = pick("minecraft version", "mc version", "游戏版本") or "1.21.1"
    mod_version = pick("mod version", "版本关键字")
    issue_type_raw = pick("issue type", "问题类型").lower()
    extra_packages = pick("extra package", "额外包名")

    issue_type = "broken" if "broken" in issue_type_raw or "破损" in issue_type_raw or "失效" in issue_type_raw else "missing"
    if loader not in ("neoforge", "fabric", "both", "forge"):
        if "fabric" in loader and "neo" in loader:
            loader = "both"
        elif "both" in loader:
            loader = "both"
        elif "fabric" in loader:
            loader = "fabric"
        elif "neoforge" in loader:
            loader = "neoforge"
        elif "forge" in loader:
            loader = "forge"
        else:
            loader = "neoforge"

    if not mod_source:
        m = re.search(r"https?://(?:www\.)?(?:modrinth\.com/(?:mod|project)/[^\s)>]+|curseforge\.com/minecraft/mc-mods/[^\s)>]+)", body or "")
        if m:
            mod_source = m.group(0)

    return {
        "mod_source": mod_source.strip(),
        "loader": loader,
        "mc_version": mc_version.strip() or "1.21.1",
        "mod_version": mod_version.strip(),
        "issue_type": issue_type,
        "extra_packages": extra_packages.strip(),
    }


def parse_comment_overrides(comment: str) -> dict[str, str]:
    """Parse optional `/jech-probe mod=... loader=... version=... type=... packages=...` overrides."""
    overrides: dict[str, str] = {}
    for line in (comment or "").splitlines():
        stripped = line.strip()
        if stripped.lower().startswith("/jech-probe"):
            tokens = stripped.split()[1:]
            for tok in tokens:
                if "=" in tok:
                    k, v = tok.split("=", 1)
                    k = k.strip().lower()
                    v = v.strip().strip("\"'")
                    if k in ("mod", "mod_source", "url", "slug"):
                        overrides["mod_source"] = v
                    elif k == "loader":
                        overrides["loader"] = v.lower()
                    elif k in ("mc", "mc_version"):
                        overrides["mc_version"] = v
                    elif k in ("ver", "version", "mod_version"):
                        overrides["mod_version"] = v
                    elif k in ("type", "issue_type"):
                        overrides["issue_type"] = v.lower()
                    elif k in ("pkg", "packages", "extra_packages"):
                        overrides["extra_packages"] = v
                elif tok.startswith("http") or ":" in tok:
                    overrides.setdefault("mod_source", tok)
    return overrides


def sanitize_slug(text: str) -> str:
    s = re.sub(r"https?://[^/]+/", "", text or "")
    s = re.sub(r"^(?:mod/|project/|plugin/|minecraft/mc-mods/|modrinth:|curseforge:|cf:)", "", s, flags=re.I)
    s = s.split("/")[0].split("?")[0]
    s = re.sub(r"[^a-zA-Z0-9._-]+", "-", s).strip("-").lower()
    return (s or "mod")[:32]


def fetch_url_text(url: str, retries: int = 3) -> str:
    headers = {"User-Agent": USER_AGENT}
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if token and ("github.com" in url or "githubusercontent.com" in url):
        headers["Authorization"] = f"Bearer {token}"
    last_err: Exception | None = None
    for attempt in range(1, retries + 1):
        try:
            req = urllib.request.Request(url, headers=headers)
            with urllib.request.urlopen(req, timeout=30) as resp:
                return resp.read().decode("utf-8", errors="replace")
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(attempt * 1.5)
    assert last_err is not None
    raise last_err


def normalize_paste_raw_url(url: str) -> tuple[str, str]:
    """Return (display_url, raw_fetch_url) for supported paste hosts."""
    clean = url.rstrip(".,;:!?)\"'`>]")

    # mclo.gs -> https://api.mclo.gs/1/raw/<id>
    m = re.match(r"https?://(?:www\.)?mclo\.gs/([A-Za-z0-9]+)", clean)
    if m:
        return (f"https://mclo.gs/{m.group(1)}", f"https://api.mclo.gs/1/raw/{m.group(1)}")
    m = re.match(r"https?://api\.mclo\.gs/1/raw/([A-Za-z0-9]+)", clean)
    if m:
        return (f"https://mclo.gs/{m.group(1)}", clean)

    # dpaste.org -> https://dpaste.org/<id>/raw
    m = re.match(r"https?://(?:www\.)?dpaste\.org/([A-Za-z0-9]+)(?:/raw)?/?$", clean)
    if m:
        return (f"https://dpaste.org/{m.group(1)}", f"https://dpaste.org/{m.group(1)}/raw")

    # paste.rs -> raw URL is itself
    m = re.match(r"https?://paste\.rs/([A-Za-z0-9._-]+)", clean)
    if m:
        return (clean, clean)

    # GitHub Gist -> raw
    m = re.match(r"https?://gist\.github\.com/([^/]+)/([A-Za-z0-9]+)(?:/raw.*)?", clean)
    if m:
        raw = clean if "/raw" in clean else f"https://gist.githubusercontent.com/{m.group(1)}/{m.group(2)}/raw"
        return (clean, raw)

    return (clean, clean)


def extract_report_from_text(text: str) -> tuple[str, str]:
    """Extract embedded payload or fetch from paste.rs / dpaste.org / mclo.gs / Gist / attachment.

    Returns (payload_text, source_url).
    """
    if not text:
        raise ValueError("Empty comment/report text")

    # 1. Direct inline encoded or JSON payload
    if B64_START in text and B64_END in text:
        return (text, "")
    if REPORT_START in text and REPORT_END in text:
        return (text, "")
    stripped = text.strip()
    if stripped.startswith("{") and '"probeId"' in stripped:
        return (stripped, "")

    # 2. Multi-host paste URLs (paste.rs, dpaste.org, mclo.gs, gist, github attachment)
    url_patterns = [
        r"https?://paste\.rs/[A-Za-z0-9._-]+",
        r"https?://(?:www\.)?dpaste\.org/[A-Za-z0-9]+(?:/raw)?",
        r"https?://(?:www\.)?mclo\.gs/[A-Za-z0-9]+",
        r"https?://api\.mclo\.gs/1/raw/[A-Za-z0-9]+",
        r"https?://gist\.githubusercontent\.com/[^\s)\"'`<>]+",
        r"https?://gist\.github\.com/[^/\s]+/[A-Za-z0-9]+(?:/raw[^\s)\"'`<>]*)?",
        r"https://github\.com/user-attachments/files/\d+/[^\s)\"'`<>]+\.(?:json|md|txt)",
        r"https://[^\s)\"'`<>]+\.(?:json|md|txt)",
    ]
    for pat in url_patterns:
        m = re.search(pat, text)
        if m:
            display_url, raw_url = normalize_paste_raw_url(m.group(0))
            body = fetch_url_text(raw_url)
            return (body, display_url)

    raise ValueError(
        "No supported JECh probe report URL (paste.rs, dpaste.org, mclo.gs, Gist, attachment) "
        "or inline report payload found in comment"
    )


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--mode", choices=["probe", "extract-report"], default="probe")
    ap.add_argument("--issue-body-file", type=Path)
    ap.add_argument("--comment-body-file", type=Path)
    ap.add_argument("--issue-number", default="")
    ap.add_argument("--mod-source", default="")
    ap.add_argument("--loader", default="")
    ap.add_argument("--mc-version", default="")
    ap.add_argument("--mod-version", default="")
    ap.add_argument("--issue-type", default="")
    ap.add_argument("--extra-packages", default="")
    ap.add_argument("--probe-id", default="")
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--out-source-url", type=Path)
    args = ap.parse_args()

    if args.mode == "extract-report":
        raw = args.comment_body_file.read_text(encoding="utf-8") if args.comment_body_file and args.comment_body_file.exists() else ""
        extracted, source_url = extract_report_from_text(raw)
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(extracted, encoding="utf-8")
        if args.out_source_url:
            args.out_source_url.parent.mkdir(parents=True, exist_ok=True)
            args.out_source_url.write_text(source_url, encoding="utf-8")
        print(f"Extracted probe report payload ({len(extracted)} chars, source={source_url or 'inline'}) to {args.out}")
        return 0

    data = {
        "mod_source": "",
        "loader": "neoforge",
        "mc_version": "1.21.1",
        "mod_version": "",
        "issue_type": "missing",
        "extra_packages": "",
    }
    if args.issue_body_file and args.issue_body_file.exists():
        data.update({k: v for k, v in parse_issue_form(args.issue_body_file.read_text(encoding="utf-8")).items() if v})
    if args.comment_body_file and args.comment_body_file.exists():
        data.update({k: v for k, v in parse_comment_overrides(args.comment_body_file.read_text(encoding="utf-8")).items() if v})

    for key, val in [
        ("mod_source", args.mod_source),
        ("loader", args.loader.lower() if args.loader else ""),
        ("mc_version", args.mc_version),
        ("mod_version", args.mod_version),
        ("issue_type", args.issue_type.lower() if args.issue_type else ""),
        ("extra_packages", args.extra_packages),
    ]:
        if val and val.strip():
            data[key] = val.strip()

    if not data["mod_source"]:
        print("ERROR: Could not determine mod_source from issue body, comment, or inputs.", file=sys.stderr)
        return 1

    slug = sanitize_slug(data["mod_source"])
    issue_num = (args.issue_number or "").strip()
    if args.probe_id and args.probe_id.strip():
        probe_id = re.sub(r"[^a-zA-Z0-9._-]+", "-", args.probe_id.strip())
    elif issue_num:
        probe_id = f"issue-{issue_num}-{slug}"
    else:
        probe_id = f"probe-{slug}"

    loaders = ["neoforge", "fabric"] if data["loader"] == "both" else [data["loader"]]
    result = {
        **data,
        "issue_number": issue_num,
        "probe_id": probe_id,
        "loaders": loaders,
    }

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
