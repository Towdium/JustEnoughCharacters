#!/usr/bin/env python3
"""Resolve and validate release version, lines, and release_type from workflow inputs or Git tags."""

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Dict, List, Tuple


TAG_SUFFIX_TO_LINE = {
    "mv": "multiple-version",
    "1.21.1": "1.21.1",
    "1.21.9+": "1.21.9+",
}

TAG_RE = re.compile(
    r"^v(?P<base>\d+\.\d+\.\d+(?:-(?:alpha|beta|rc)[.\d]*)?)(?:-(?P<suffix>mv|1\.21\.1|1\.21\.9\+))?$"
)


def parse_tag(tag: str) -> Tuple[str, str, str]:
    m = TAG_RE.match(tag.strip())
    if not m:
        raise ValueError(
            f"Unsupported tag format '{tag}'. Expected vX.Y.Z[-(alpha|beta|rc).N][-(mv|1.21.1|1.21.9+)]"
        )
    version = m.group("base")
    suffix = m.group("suffix")
    lines = TAG_SUFFIX_TO_LINE[suffix] if suffix else "all"
    lower = version.lower()
    if "-alpha" in lower:
        rel_type = "alpha"
    elif "-beta" in lower or "-rc" in lower:
        rel_type = "beta"
    else:
        rel_type = "release"
    return version, rel_type, lines


def read_gradle_version(props_path: Path) -> str:
    props: Dict[str, str] = {}
    for line in props_path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        props[k.strip()] = v.strip()
    if "verspec" not in props or "verbuild" not in props:
        raise ValueError(f"{props_path} missing verspec or verbuild")
    return f"{props['verspec']}.{props['verbuild']}"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--tag", default="", help="Git tag name if triggered by tag push")
    ap.add_argument("--version", default="", help="Explicit version input (optional)")
    ap.add_argument("--release-type", default="", help="Explicit release type (alpha|beta|release)")
    ap.add_argument("--lines", default="all", help="'all' or comma-separated lines")
    ap.add_argument("--gradle-props", action="append", default=[], help="Mapping line=path/to/gradle.properties")
    ap.add_argument("--github-output", default="", help="Path to $GITHUB_OUTPUT file")
    args = ap.parse_args()

    version = args.version.strip().lstrip("v")
    rel_type = args.release_type.strip().lower()
    lines = args.lines.strip() or "all"

    if args.tag.strip():
        tag_ver, tag_rel, tag_lines = parse_tag(args.tag.strip())
        if not version:
            version = tag_ver
        if not rel_type:
            rel_type = tag_rel
        if lines == "all" and tag_lines != "all":
            lines = tag_lines

    if not rel_type:
        lower = version.lower()
        rel_type = "alpha" if "-alpha" in lower else ("beta" if ("-beta" in lower or "-rc" in lower) else "release")

    # Validate against checked-out gradle.properties files when provided
    detected: Dict[str, str] = {}
    for entry in args.gradle_props:
        line_key, path_str = entry.split("=", 1)
        detected[line_key.strip()] = read_gradle_version(Path(path_str.strip()))

    if detected:
        unique_versions = sorted(set(detected.values()))
        if not version:
            if len(unique_versions) != 1:
                print(
                    f"ERROR: Version mismatch across branches: {json.dumps(detected)}. "
                    f"Align gradle.properties or pass explicit version.",
                    file=sys.stderr,
                )
                return 1
            version = unique_versions[0]
        else:
            # Strip prerelease suffix (-beta.1) when comparing against gradle.properties numeric X.Y.Z
            numeric_ver = version.split("-", 1)[0]
            mismatches = {k: v for k, v in detected.items() if v != version and v != numeric_ver}
            if mismatches:
                print(
                    f"ERROR: Requested version '{version}' does not match gradle.properties: {json.dumps(mismatches)}",
                    file=sys.stderr,
                )
                return 1

    if not version:
        print("ERROR: Could not determine release version.", file=sys.stderr)
        return 1

    all_lines = ["multiple-version", "1.21.1", "1.21.9+"]
    selected = all_lines if lines == "all" else [s.strip() for s in lines.split(",") if s.strip()]
    for s in selected:
        if s not in all_lines:
            print(f"ERROR: Unknown line '{s}'. Valid: {all_lines}", file=sys.stderr)
            return 1

    release_tag = f"v{version}" if len(selected) > 1 else f"v{version}-{'mv' if selected[0] == 'multiple-version' else selected[0]}"

    result = {
        "version": version,
        "release_type": rel_type,
        "lines": ",".join(selected),
        "build_mv": "true" if "multiple-version" in selected else "false",
        "build_1211": "true" if "1.21.1" in selected else "false",
        "build_1219p": "true" if "1.21.9+" in selected else "false",
        "release_tag": release_tag,
    }
    print(json.dumps(result, indent=2))

    if args.github_output:
        with Path(args.github_output).open("a", encoding="utf-8") as f:
            for k, v in result.items():
                f.write(f"{k}={v}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
