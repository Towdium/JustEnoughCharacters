#!/usr/bin/env python3
"""Resolve and download a target Minecraft mod jar from Modrinth, CurseForge, or a direct URL."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

USER_AGENT = "jech-compat-probe/0.1 (github:Towdium/JustEnoughCharacters)"
MODRINTH_API = "https://api.modrinth.com/v2"
CURSEFORGE_API = "https://api.curseforge.com/v1"
CF_LOADER_IDS = {"forge": 1, "fabric": 4, "quilt": 5, "neoforge": 6}


def http_json(url: str, headers: dict[str, str] | None = None, retries: int = 3) -> object:
    hdrs = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        hdrs.update(headers)
    last_err: Exception | None = None
    for attempt in range(1, retries + 1):
        try:
            req = urllib.request.Request(url, headers=hdrs)
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(attempt * 1.5)
    assert last_err is not None
    raise last_err


def download_file(url: str, dest: Path, expected_sha1: str | None = None, retries: int = 3) -> str:
    dest.parent.mkdir(parents=True, exist_ok=True)
    last_err: Exception | None = None
    for attempt in range(1, retries + 1):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=90) as resp, dest.open("wb") as out:
                sha1 = hashlib.sha1()
                sha256 = hashlib.sha256()
                while True:
                    chunk = resp.read(65536)
                    if not chunk:
                        break
                    out.write(chunk)
                    sha1.update(chunk)
                    sha256.update(chunk)
            if expected_sha1 and sha1.hexdigest().lower() != expected_sha1.lower():
                raise RuntimeError(f"SHA-1 mismatch for {dest.name}: expected {expected_sha1}, got {sha1.hexdigest()}")
            if not zipfile.is_zipfile(dest):
                raise RuntimeError(f"Downloaded file is not a valid jar/zip archive: {dest}")
            return sha256.hexdigest()
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(attempt * 1.5)
    assert last_err is not None
    raise last_err


def parse_source(source: str) -> tuple[str, str, str]:
    """Return (provider, identifier, optional_version_id)."""
    s = source.strip()
    if s.startswith("modrinth:"):
        return ("modrinth", s.split(":", 1)[1].strip(), "")
    if s.startswith("curseforge:") or s.startswith("cf:"):
        return ("curseforge", s.split(":", 1)[1].strip(), "")

    m = re.match(r"https?://(?:www\.)?modrinth\.com/(?:mod|project|plugin)/([^/?#]+)(?:/version/([^/?#]+))?", s, re.I)
    if m:
        return ("modrinth", m.group(1), m.group(2) or "")

    m = re.match(r"https?://(?:www\.)?curseforge\.com/minecraft/mc-mods/([^/?#]+)", s, re.I)
    if m:
        return ("curseforge", m.group(1), "")

    if re.match(r"https?://", s, re.I):
        return ("direct", s, "")

    # Default bare slug -> Modrinth
    return ("modrinth", s, "")


def resolve_modrinth(slug: str, version_id: str, mc: str, loader: str, version_filter: str, out_dir: Path) -> dict:
    project = http_json(f"{MODRINTH_API}/project/{urllib.parse.quote(slug)}")
    mod_name = project.get("title") or slug
    source_url = f"https://modrinth.com/mod/{project.get('slug') or slug}"

    if version_id:
        chosen = http_json(f"{MODRINTH_API}/version/{urllib.parse.quote(version_id)}")
    else:
        query = urllib.parse.urlencode({
            "game_versions": json.dumps([mc]),
            "loaders": json.dumps([loader]),
        })
        versions = http_json(f"{MODRINTH_API}/project/{urllib.parse.quote(slug)}/version?{query}")
        if not versions:
            raise RuntimeError(f"No Modrinth versions found for '{slug}' on MC {mc} ({loader})")

        filtered = versions
        if version_filter:
            vf = version_filter.lower()
            filtered = [
                v for v in versions
                if vf in (v.get("version_number") or "").lower()
                or vf in (v.get("name") or "").lower()
                or any(vf in (f.get("filename") or "").lower() for f in (v.get("files") or []))
            ]
            if not filtered:
                raise RuntimeError(f"No Modrinth versions for '{slug}' matched filter '{version_filter}'")

        # Prefer release > beta > alpha, then newest date_published
        rank = {"release": 0, "beta": 1, "alpha": 2}
        filtered.sort(key=lambda v: (rank.get(v.get("version_type", "alpha"), 3), -(int(re.sub(r"\D", "", (v.get("date_published") or "0")[:19]) or 0))))
        chosen = filtered[0]

    files = [f for f in (chosen.get("files") or []) if (f.get("filename") or "").endswith(".jar")]
    primary = [f for f in files if f.get("primary")] or files
    if not primary:
        raise RuntimeError(f"Modrinth version {chosen.get('id')} has no .jar file")
    file_info = primary[0]
    filename = file_info["filename"]
    url = file_info["url"]
    sha1 = (file_info.get("hashes") or {}).get("sha1")

    jar_path = out_dir / filename
    sha256 = download_file(url, jar_path, expected_sha1=sha1)
    return {
        "provider": "modrinth",
        "modName": mod_name,
        "modVersion": chosen.get("version_number") or chosen.get("name") or "",
        "fileName": filename,
        "jarPath": str(jar_path.resolve()),
        "downloadUrl": url,
        "sourceUrl": source_url,
        "sha256": sha256,
        "loader": loader,
        "mcVersion": mc,
    }


def resolve_curseforge(ident: str, mc: str, loader: str, version_filter: str, out_dir: Path) -> dict:
    api_key = os.environ.get("CF_API_KEY", "").strip()
    if not api_key:
        raise RuntimeError("CF_API_KEY environment variable is required to resolve CurseForge mods")
    headers = {"x-api-key": api_key}

    if ident.isdigit():
        mod_data = http_json(f"{CURSEFORGE_API}/mods/{ident}", headers=headers)["data"]
    else:
        q = urllib.parse.urlencode({"gameId": 432, "classId": 6, "slug": ident})
        hits = http_json(f"{CURSEFORGE_API}/mods/search?{q}", headers=headers).get("data") or []
        if not hits:
            raise RuntimeError(f"CurseForge mod slug '{ident}' not found")
        mod_data = hits[0]

    mod_id = mod_data["id"]
    mod_name = mod_data.get("name") or ident
    source_url = (mod_data.get("links") or {}).get("websiteUrl") or f"https://www.curseforge.com/minecraft/mc-mods/{mod_data.get('slug', ident)}"

    loader_id = CF_LOADER_IDS.get(loader)
    params = {"gameVersion": mc, "pageSize": 50}
    if loader_id:
        params["modLoaderType"] = loader_id
    files = http_json(f"{CURSEFORGE_API}/mods/{mod_id}/files?{urllib.parse.urlencode(params)}", headers=headers).get("data") or []
    if not files:
        raise RuntimeError(f"No CurseForge files found for '{mod_name}' on MC {mc} ({loader})")

    if version_filter:
        vf = version_filter.lower()
        files = [f for f in files if vf in (f.get("fileName") or "").lower() or vf in (f.get("displayName") or "").lower()]
        if not files:
            raise RuntimeError(f"No CurseForge files matched filter '{version_filter}'")

    files.sort(key=lambda f: (f.get("releaseType", 3), -(f.get("id", 0))))
    chosen = files[0]
    filename = chosen["fileName"]
    fid = int(chosen["id"])
    url = chosen.get("downloadUrl") or f"https://edge.forgecdn.net/files/{fid // 1000}/{fid % 1000:03d}/{urllib.parse.quote(filename)}"
    jar_path = out_dir / filename
    try:
        sha256 = download_file(url, jar_path)
    except urllib.error.HTTPError:
        alt_url = f"https://mediafilez.forgecdn.net/files/{fid // 1000}/{fid % 1000:03d}/{urllib.parse.quote(filename)}"
        sha256 = download_file(alt_url, jar_path)
        url = alt_url

    return {
        "provider": "curseforge",
        "modName": mod_name,
        "modVersion": chosen.get("displayName") or filename,
        "fileName": filename,
        "jarPath": str(jar_path.resolve()),
        "downloadUrl": url,
        "sourceUrl": source_url,
        "sha256": sha256,
        "loader": loader,
        "mcVersion": mc,
    }


def resolve_direct(url: str, mc: str, loader: str, out_dir: Path) -> dict:
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        raise RuntimeError("Direct jar URL must use https://")
    filename = Path(urllib.parse.unquote(parsed.path)).name or "target-mod.jar"
    if not filename.endswith(".jar"):
        filename += ".jar"
    jar_path = out_dir / filename
    sha256 = download_file(url, jar_path)
    return {
        "provider": "direct",
        "modName": filename.removesuffix(".jar"),
        "modVersion": "",
        "fileName": filename,
        "jarPath": str(jar_path.resolve()),
        "downloadUrl": url,
        "sourceUrl": url,
        "sha256": sha256,
        "loader": loader,
        "mcVersion": mc,
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--source", required=True)
    ap.add_argument("--loader", required=True, choices=["neoforge", "fabric"])
    ap.add_argument("--mc-version", default="1.21.1")
    ap.add_argument("--mod-version", default="")
    ap.add_argument("--out-dir", type=Path, required=True)
    ap.add_argument("--out-meta", type=Path, required=True)
    args = ap.parse_args()

    provider, ident, version_id = parse_source(args.source)
    if provider == "modrinth":
        meta = resolve_modrinth(ident, version_id, args.mc_version, args.loader, args.mod_version, args.out_dir)
    elif provider == "curseforge":
        meta = resolve_curseforge(ident, args.mc_version, args.loader, args.mod_version, args.out_dir)
    else:
        meta = resolve_direct(ident, args.mc_version, args.loader, args.out_dir)

    args.out_meta.parent.mkdir(parents=True, exist_ok=True)
    args.out_meta.write_text(json.dumps(meta, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(meta, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
