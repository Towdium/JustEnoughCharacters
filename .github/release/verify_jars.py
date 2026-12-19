#!/usr/bin/env python3
"""Verify built JECH release JARs, validate embedded mod metadata, and emit SHA256SUMS + manifest."""

import argparse
import hashlib
import json
import os
import re
import shutil
import sys
import zipfile
from pathlib import Path
from typing import Dict, List, Optional


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_toml_field(text: str, key: str) -> Optional[str]:
    m = re.search(rf'(?m)^\s*{re.escape(key)}\s*=\s*"([^"]*)"', text)
    return m.group(1) if m else None


def inspect_jar_metadata(jar_path: Path, loader: str, expected_mod_id: str, expected_version: str) -> List[str]:
    errors: List[str] = []
    if not jar_path.is_file():
        return [f"Missing JAR: {jar_path}"]
    size = jar_path.stat().st_size
    if size < 10_000:
        errors.append(f"JAR suspiciously small ({size} bytes): {jar_path.name}")
    lower = jar_path.name.lower()
    for bad in ("-sources.jar", "-dev.jar", "-dev-shadow.jar", "-javadoc.jar"):
        if lower.endswith(bad):
            errors.append(f"Refusing non-release artifact: {jar_path.name}")

    try:
        with zipfile.ZipFile(jar_path, "r") as zf:
            names = set(zf.namelist())
            if loader == "fabric":
                if "fabric.mod.json" not in names:
                    errors.append(f"{jar_path.name}: missing fabric.mod.json")
                else:
                    meta = json.loads(zf.read("fabric.mod.json").decode("utf-8"))
                    if meta.get("id") != expected_mod_id:
                        errors.append(f"{jar_path.name}: fabric.mod.json id={meta.get('id')!r} != {expected_mod_id!r}")
                    if meta.get("version") != expected_version:
                        errors.append(f"{jar_path.name}: fabric.mod.json version={meta.get('version')!r} != {expected_version!r}")
            elif loader == "neoforge":
                toml_name = "META-INF/neoforge.mods.toml" if "META-INF/neoforge.mods.toml" in names else "META-INF/mods.toml"
                if toml_name not in names:
                    errors.append(f"{jar_path.name}: missing META-INF/neoforge.mods.toml")
                else:
                    raw = zf.read(toml_name).decode("utf-8")
                    mod_id = parse_toml_field(raw, "modId")
                    ver = parse_toml_field(raw, "version")
                    if mod_id != expected_mod_id:
                        errors.append(f"{jar_path.name}: {toml_name} modId={mod_id!r} != {expected_mod_id!r}")
                    if ver == "${file.jarVersion}":
                        mf = zf.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace") if "META-INF/MANIFEST.MF" in names else ""
                        m = re.search(r"(?m)^Implementation-Version:\s*(\S+)", mf)
                        ver = m.group(1) if m else ver
                    if ver != expected_version:
                        errors.append(f"{jar_path.name}: {toml_name} version={ver!r} != {expected_version!r}")
            elif loader == "forge":
                if "META-INF/mods.toml" not in names:
                    errors.append(f"{jar_path.name}: missing META-INF/mods.toml")
                else:
                    raw = zf.read("META-INF/mods.toml").decode("utf-8")
                    mod_id = parse_toml_field(raw, "modId")
                    ver = parse_toml_field(raw, "version")
                    if mod_id != expected_mod_id:
                        errors.append(f"{jar_path.name}: mods.toml modId={mod_id!r} != {expected_mod_id!r}")
                    if ver == "${file.jarVersion}":
                        mf = zf.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace") if "META-INF/MANIFEST.MF" in names else ""
                        m = re.search(r"(?m)^Implementation-Version:\s*(\S+)", mf)
                        ver = m.group(1) if m else ver
                    if ver != expected_version:
                        errors.append(f"{jar_path.name}: mods.toml version={ver!r} != {expected_version!r}")
                if "META-INF/MANIFEST.MF" in names:
                    mf = zf.read("META-INF/MANIFEST.MF").decode("utf-8", errors="replace")
                    if "MixinConfigs:" not in mf:
                        errors.append(f"{jar_path.name}: Forge MANIFEST.MF missing MixinConfigs")
    except zipfile.BadZipFile:
        errors.append(f"Corrupt ZIP/JAR: {jar_path}")
    return errors


def main() -> int:
    ap = argparse.ArgumentParser(description="Verify built JECH JARs and emit SHA256SUMS + manifest.")
    ap.add_argument("--targets", required=True, help="Path to targets.json")
    ap.add_argument("--version", required=True, help="Expected JECH version (e.g. 5.1.0)")
    ap.add_argument("--lines", default="all", help="Comma-separated lines or 'all'")
    ap.add_argument("--target-ids", default="", help="Optional comma-separated target IDs to subset")
    ap.add_argument("--source-dir", default="", help="Repo checkout dir (used with jar_relpath)")
    ap.add_argument("--flat-dir", default="", help="Flat directory containing already-collected JARs")
    ap.add_argument("--stage-dir", default="", help="Optional output directory to copy verified JARs into")
    ap.add_argument("--manifest-out", default="", help="Optional path to write release-manifest.json")
    ap.add_argument("--checksums-out", default="", help="Optional path to write SHA256SUMS.txt")
    args = ap.parse_args()

    cfg = json.loads(Path(args.targets).read_text(encoding="utf-8"))
    mod_id = cfg["project"]["mod_id"]
    selected_lines = set(cfg["lines"].keys()) if args.lines == "all" else {s.strip() for s in args.lines.split(",") if s.strip()}
    selected_ids = {s.strip() for s in args.target_ids.split(",") if s.strip()}

    targets = [
        t for t in cfg["targets"]
        if t["line"] in selected_lines and (not selected_ids or t["id"] in selected_ids)
    ]
    if not targets:
        print(f"ERROR: No targets matched lines={args.lines!r} target_ids={args.target_ids!r}", file=sys.stderr)
        return 1

    stage_dir = Path(args.stage_dir) if args.stage_dir else None
    if stage_dir:
        stage_dir.mkdir(parents=True, exist_ok=True)

    all_errors: List[str] = []
    manifest_entries: List[Dict[str, object]] = []
    checksum_lines: List[str] = []

    for t in targets:
        rel = t["jar_relpath"].format(version=args.version)
        jar_name = Path(rel).name
        if args.flat_dir:
            src_jar = Path(args.flat_dir) / jar_name
        elif args.source_dir:
            src_jar = Path(args.source_dir) / rel
        else:
            print("ERROR: Either --source-dir or --flat-dir must be provided", file=sys.stderr)
            return 2

        errs = inspect_jar_metadata(src_jar, t["loader"], mod_id, args.version)
        if errs:
            all_errors.extend(errs)
            continue

        digest = sha256_file(src_jar)
        size = src_jar.stat().st_size
        final_path = src_jar
        if stage_dir:
            final_path = stage_dir / jar_name
            if src_jar.resolve() != final_path.resolve():
                shutil.copy2(src_jar, final_path)

        checksum_lines.append(f"{digest}  {jar_name}")
        entry = dict(t)
        entry.update({
            "filename": jar_name,
            "path": str(final_path),
            "size_bytes": size,
            "sha256": digest,
        })
        manifest_entries.append(entry)
        print(f"[OK] {t['id']:18s} | {jar_name:44s} | {size:9d} B | {digest[:12]}")

    if all_errors:
        print("\nVerification FAILED:", file=sys.stderr)
        for err in all_errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    if args.checksums_out:
        out = Path(args.checksums_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text("\n".join(checksum_lines) + "\n", encoding="utf-8")

    if args.manifest_out:
        out = Path(args.manifest_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "version": args.version,
            "project": cfg["project"],
            "lines": {k: v for k, v in cfg["lines"].items() if k in selected_lines},
            "artifacts": manifest_entries,
        }
        out.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print(f"\nVerified {len(manifest_entries)} artifact(s) cleanly for JECH {args.version}.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
