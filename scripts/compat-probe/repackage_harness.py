#!/usr/bin/env python3
"""Instantly repackage a prebuilt JECh probe harness template jar with a fresh
probe-manifest.json — zero Gradle / Minecraft recompilation required (~0.1s).

- For Fabric: replaces `me/towdium/jecharacters/probe/probe-manifest.json` in the jar root.
- For NeoForge: replaces `me/towdium/jecharacters/probe/probe-manifest.json` inside the
  nested `META-INF/jarjar/*probe-coremod-neoforge*.jar` library jar, preserving zero
  JPMS split packages.
"""

from __future__ import annotations

import argparse
import io
import json
import zipfile
from pathlib import Path

MANIFEST_ENTRY = "me/towdium/jecharacters/probe/probe-manifest.json"


def replace_entry_in_zip_bytes(raw_bytes: bytes, entry_path: str, new_payload: bytes) -> bytes:
    buf = io.BytesIO()
    replaced = False
    with zipfile.ZipFile(io.BytesIO(raw_bytes), "r") as zin, zipfile.ZipFile(buf, "w") as zout:
        for info in zin.infolist():
            if info.filename == entry_path:
                zout.writestr(entry_path, new_payload, compress_type=zipfile.ZIP_DEFLATED)
                replaced = True
            else:
                zout.writestr(info, zin.read(info.filename))
        if not replaced:
            zout.writestr(entry_path, new_payload, compress_type=zipfile.ZIP_DEFLATED)
    return buf.getvalue()


def repackage(template_jar: Path, loader: str, manifest_path: Path, out_jar: Path) -> None:
    manifest_bytes = manifest_path.read_bytes()
    manifest_obj = json.loads(manifest_bytes.decode("utf-8"))
    expected_probe_id = manifest_obj.get("probeId", "")

    out_jar.parent.mkdir(parents=True, exist_ok=True)
    loader = loader.lower()

    if loader == "fabric":
        replaced = False
        with zipfile.ZipFile(template_jar, "r") as zin, zipfile.ZipFile(out_jar, "w") as zout:
            for info in zin.infolist():
                if info.filename == MANIFEST_ENTRY:
                    zout.writestr(MANIFEST_ENTRY, manifest_bytes, compress_type=zipfile.ZIP_DEFLATED)
                    replaced = True
                else:
                    zout.writestr(info, zin.read(info.filename))
            if not replaced:
                zout.writestr(MANIFEST_ENTRY, manifest_bytes, compress_type=zipfile.ZIP_DEFLATED)

        # Self-verify
        with zipfile.ZipFile(out_jar, "r") as zcheck:
            got = json.loads(zcheck.read(MANIFEST_ENTRY).decode("utf-8"))
            assert got.get("probeId") == expected_probe_id, f"probeId mismatch: {got.get('probeId')}"

    elif loader == "neoforge":
        nested_updated = False
        with zipfile.ZipFile(template_jar, "r") as zin, zipfile.ZipFile(out_jar, "w") as zout:
            for info in zin.infolist():
                if info.filename == MANIFEST_ENTRY:
                    # Keep manifest exclusively inside coremod jarJar (no JPMS duplicate resource)
                    continue
                data = zin.read(info.filename)
                if info.filename.startswith("META-INF/jarjar/") and "probe-coremod-neoforge" in info.filename and info.filename.endswith(".jar"):
                    updated_nested = replace_entry_in_zip_bytes(data, MANIFEST_ENTRY, manifest_bytes)
                    # Preserve compression type of nested jarJar entry
                    new_info = zipfile.ZipInfo(info.filename, date_time=info.date_time)
                    new_info.compress_type = info.compress_type
                    new_info.external_attr = info.external_attr
                    zout.writestr(new_info, updated_nested)
                    nested_updated = True
                else:
                    zout.writestr(info, data)
        if not nested_updated:
            raise RuntimeError(f"Could not find nested probe-coremod-neoforge jar inside {template_jar}")

        # Self-verify embedded manifest and zero JPMS split packages
        with zipfile.ZipFile(out_jar, "r") as zcheck:
            assert MANIFEST_ENTRY not in zcheck.namelist(), "Outer jar must not duplicate manifest"
            nested_name = [
                n for n in zcheck.namelist()
                if n.startswith("META-INF/jarjar/") and "probe-coremod-neoforge" in n and n.endswith(".jar")
            ][0]
            outer_pkgs = {n.rsplit("/", 1)[0] for n in zcheck.namelist() if n.endswith(".class") and "/" in n}
            with zipfile.ZipFile(io.BytesIO(zcheck.read(nested_name)), "r") as zn:
                got = json.loads(zn.read(MANIFEST_ENTRY).decode("utf-8"))
                assert got.get("probeId") == expected_probe_id, f"probeId mismatch: {got.get('probeId')}"
                inner_pkgs = {n.rsplit("/", 1)[0] for n in zn.namelist() if n.endswith(".class") and "/" in n}
            overlap = outer_pkgs & inner_pkgs
            assert not overlap, f"JPMS split package detected: {overlap}"
    else:
        raise ValueError(f"Unsupported loader: {loader}")

    print(f"Repackaged {loader} probe harness -> {out_jar} (probeId={expected_probe_id}, candidates={len(manifest_obj.get('candidates', []))})")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--template", type=Path, required=True)
    ap.add_argument("--loader", required=True, choices=["neoforge", "fabric"])
    ap.add_argument("--manifest", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    args = ap.parse_args()
    repackage(args.template, args.loader, args.manifest, args.out)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
