#!/usr/bin/env python3
"""Zero-dependency Python 3 publisher for JustEnoughCharacters (Modrinth + CurseForge).

Features:
- Driven by release-manifest.json produced by verify_jars.py
- Modrinth v2 idempotency check (skips already-published version+loader+game_versions)
- Dynamic CurseForge gameVersion / loader / environment / Java ID resolution (no brittle hardcoded IDs)
- Exponential backoff retries on transient HTTP/network errors
- Safe --dry-run mode and Markdown summary generation for GITHUB_STEP_SUMMARY
"""

import argparse
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Dict, List, Optional, Set, Tuple


LOADER_DISPLAY = {
    "fabric": "Fabric",
    "forge": "Forge",
    "neoforge": "NeoForge",
}

CF_LOADER_NAMES = {
    "fabric": "Fabric",
    "forge": "Forge",
    "neoforge": "NeoForge",
}


def http_get_json(url: str, headers: Dict[str, str], retries: int = 3) -> object:
    last_err: Optional[Exception] = None
    for attempt in range(1, retries + 1):
        try:
            req = urllib.request.Request(url, headers=headers)
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except Exception as e:
            last_err = e
            if attempt < retries:
                time.sleep(2 ** attempt)
    raise RuntimeError(f"GET {url} failed after {retries} attempts: {last_err}")


def curl_multipart_post(url: str, headers: Dict[str, str], fields: Dict[str, str], file_path: Path, retries: int = 3) -> Dict[str, object]:
    cmd = ["curl", "-sS", "-w", "\nHTTP:%{http_code}", "-X", "POST", url]
    for k, v in headers.items():
        cmd += ["-H", f"{k}: {v}"]
    for k, v in fields.items():
        cmd += ["-F", f"{k}={v}"]
    cmd += ["-F", f"file=@{file_path}"]

    last_err = ""
    for attempt in range(1, retries + 1):
        try:
            raw = subprocess.check_output(cmd, text=True)
            body, code_str = raw.rsplit("\nHTTP:", 1)
            code = int(code_str.strip())
            if 200 <= code < 300:
                return json.loads(body)
            last_err = f"HTTP {code}: {body[:500]}"
            if code in (429, 500, 502, 503, 504) and attempt < retries:
                time.sleep(3 * attempt)
                continue
            raise RuntimeError(last_err)
        except subprocess.CalledProcessError as e:
            last_err = str(e)
            if attempt < retries:
                time.sleep(3 * attempt)
                continue
            raise RuntimeError(last_err)
    raise RuntimeError(f"POST {url} failed: {last_err}")


def load_changelog_for_line(changelog_dir: Optional[Path], fallback_file: Optional[Path], line: str) -> str:
    if changelog_dir:
        candidate = changelog_dir / f"changelog-line-{line}.md"
        if candidate.is_file():
            return candidate.read_text(encoding="utf-8").strip()
    if fallback_file and fallback_file.is_file():
        return fallback_file.read_text(encoding="utf-8").strip()
    return ""


class CurseForgeResolver:
    """Dynamically resolves CurseForge numeric version IDs for MC versions, loaders, env, and Java."""

    def __init__(self, token: str, user_agent: str):
        headers = {"X-Api-Token": token, "User-Agent": user_agent}
        types = http_get_json("https://minecraft.curseforge.com/api/game/version-types", headers)
        versions = http_get_json("https://minecraft.curseforge.com/api/game/versions", headers)

        type_by_id: Dict[int, str] = {}
        for t in types:
            slug = str(t.get("slug") or t.get("name") or "").lower()
            type_by_id[int(t["id"])] = slug

        self.mc_versions: Dict[str, int] = {}
        self.loaders: Dict[str, int] = {}
        self.environments: Dict[str, int] = {}
        self.javas: Dict[str, int] = {}

        for v in versions:
            vid = int(v["id"])
            name = str(v.get("name", "")).strip()
            tslug = type_by_id.get(int(v.get("gameVersionTypeID", -1)), "")
            if tslug.startswith("minecraft-"):
                # Prefer exact non-snapshot Minecraft release entries
                self.mc_versions[name] = vid
            elif tslug == "modloader":
                self.loaders[name.lower()] = vid
            elif tslug == "environment":
                self.environments[name.lower()] = vid
            elif tslug == "java":
                self.javas[name.lower()] = vid

    def resolve(self, target: Dict[str, object]) -> Tuple[List[int], List[str]]:
        ids: List[int] = []
        warnings: List[str] = []

        for gv in target["game_versions"]:
            vid = self.mc_versions.get(str(gv))
            if vid is not None:
                ids.append(vid)
            else:
                warnings.append(f"CF missing MC version '{gv}'")

        loader_name = CF_LOADER_NAMES[str(target["loader"])].lower()
        lid = self.loaders.get(loader_name)
        if lid is not None:
            ids.append(lid)
        else:
            warnings.append(f"CF missing loader '{loader_name}'")

        env_name = str(target.get("environment", "Client")).lower()
        eid = self.environments.get(env_name)
        if eid is not None:
            ids.append(eid)

        java_name = str(target.get("java_version", "")).lower()
        if java_name:
            jid = self.javas.get(java_name)
            if jid is not None:
                ids.append(jid)
            else:
                warnings.append(f"CF does not list '{target.get('java_version')}' yet (omitted)")

        return sorted(set(ids)), warnings


def fetch_existing_modrinth_keys(project_id: str, user_agent: str) -> Set[Tuple[str, Tuple[str, ...], Tuple[str, ...]]]:
    data = http_get_json(
        f"https://api.modrinth.com/v2/project/{project_id}/version",
        {"User-Agent": user_agent},
    )
    keys: Set[Tuple[str, Tuple[str, ...], Tuple[str, ...]]] = set()
    for v in data:
        keys.add((
            str(v.get("version_number", "")),
            tuple(sorted(str(x) for x in v.get("loaders", []))),
            tuple(sorted(str(x) for x in v.get("game_versions", []))),
        ))
    return keys


def main() -> int:
    ap = argparse.ArgumentParser(description="Publish verified JECH JARs to Modrinth and/or CurseForge.")
    ap.add_argument("--manifest", required=True, help="Path to release-manifest.json")
    ap.add_argument("--release-type", default="release", choices=["alpha", "beta", "release"])
    ap.add_argument("--platforms", default="modrinth,curseforge", help="Comma-separated: modrinth, curseforge")
    ap.add_argument("--changelog-dir", default="", help="Directory with changelog-line-<line>.md files")
    ap.add_argument("--fallback-changelog", default="", help="Fallback Markdown changelog file")
    ap.add_argument("--jar-dir", default="", help="Optional override directory where JAR files live")
    ap.add_argument("--dry-run", action="store_true", help="Validate payloads and APIs without uploading")
    ap.add_argument("--summary-out", default="", help="Optional Markdown summary output file")
    args = ap.parse_args()

    manifest = json.loads(Path(args.manifest).read_text(encoding="utf-8"))
    version = str(manifest["version"])
    project = manifest["project"]
    artifacts: List[Dict[str, object]] = manifest["artifacts"]
    platforms = {p.strip().lower() for p in args.platforms.split(",") if p.strip()}
    user_agent = f"Towdium/JustEnoughCharacters/{version} (github-actions-release)"

    changelog_dir = Path(args.changelog_dir) if args.changelog_dir else None
    fallback_cl = Path(args.fallback_changelog) if args.fallback_changelog else None
    jar_dir_override = Path(args.jar_dir) if args.jar_dir else None

    mr_token = os.environ.get("MODRINTH_TOKEN") or os.environ.get("MR_TOKEN") or ""
    cf_token = os.environ.get("CURSEFORGE_UPLOAD_TOKEN") or os.environ.get("CF_TOKEN") or ""

    if "modrinth" in platforms and not args.dry_run and not mr_token:
        print("ERROR: MODRINTH_TOKEN is required to publish to Modrinth", file=sys.stderr)
        return 2
    if "curseforge" in platforms and not args.dry_run and not cf_token:
        print("ERROR: CURSEFORGE_UPLOAD_TOKEN is required to publish to CurseForge", file=sys.stderr)
        return 2

    mr_existing: Set[Tuple[str, Tuple[str, ...], Tuple[str, ...]]] = set()
    if "modrinth" in platforms:
        try:
            mr_existing = fetch_existing_modrinth_keys(project["modrinth_project_id"], user_agent)
        except Exception as e:
            if not args.dry_run:
                raise
            print(f"[WARN] Modrinth existing version check skipped in dry-run: {e}")

    cf_resolver: Optional[CurseForgeResolver] = None
    if "curseforge" in platforms and cf_token:
        cf_resolver = CurseForgeResolver(cf_token, user_agent)
    elif "curseforge" in platforms and args.dry_run:
        print("[INFO] CURSEFORGE_UPLOAD_TOKEN not set; skipping live CurseForge ID lookup in dry-run.")

    summary_rows: List[str] = [
        f"## Store Publish Summary (`{version}`, `{args.release_type}`{' — DRY RUN' if args.dry_run else ''})",
        "",
        "| Target | File | Modrinth | CurseForge |",
        "| :--- | :--- | :--- | :--- |",
    ]

    failures: List[str] = []

    for art in artifacts:
        tid = str(art["id"])
        loader = str(art["loader"])
        mc_label = str(art["mc_label"])
        line = str(art["line"])
        filename = str(art["filename"])
        jar_path = (jar_dir_override / filename) if jar_dir_override else Path(str(art["path"]))
        if not jar_path.is_file():
            failures.append(f"{tid}: missing JAR at {jar_path}")
            summary_rows.append(f"| `{tid}` | `{filename}` | MISSING | MISSING |")
            continue

        changelog_text = load_changelog_for_line(changelog_dir, fallback_cl, line)
        display_name = f"JustEnoughCharacters {version} ({mc_label} {LOADER_DISPLAY[loader]})"
        mr_status = "—"
        cf_status = "—"

        # --- Modrinth ---
        if "modrinth" in platforms:
            key = (version, (loader,), tuple(sorted(str(x) for x in art["game_versions"])))
            if key in mr_existing:
                mr_status = "SKIP (already exists)"
                print(f"[Modrinth] SKIP {tid}: already published for {version} {loader} {art['game_versions']}")
            else:
                payload = {
                    "name": display_name,
                    "version_number": version,
                    "changelog": changelog_text,
                    "dependencies": [],
                    "game_versions": art["game_versions"],
                    "version_type": args.release_type,
                    "loaders": [loader],
                    "featured": True,
                    "status": "listed",
                    "project_id": project["modrinth_project_id"],
                    "file_parts": ["file"],
                    "primary_file": "file",
                }
                if args.dry_run:
                    mr_status = f"DRY-RUN ({','.join(art['game_versions'])})"
                    print(f"[Modrinth] DRY-RUN {tid}: {display_name} -> {art['game_versions']}")
                else:
                    try:
                        resp = curl_multipart_post(
                            "https://api.modrinth.com/v2/version",
                            {"Authorization": mr_token, "User-Agent": user_agent},
                            {"data": json.dumps(payload, ensure_ascii=False)},
                            jar_path,
                        )
                        url = f"https://modrinth.com/mod/{project['modrinth_slug']}/version/{resp['id']}"
                        mr_status = f"[Uploaded]({url})"
                        print(f"[Modrinth] OK {tid}: {url}")
                    except Exception as e:
                        mr_status = f"FAILED"
                        failures.append(f"Modrinth {tid}: {e}")
                        print(f"[Modrinth] FAIL {tid}: {e}", file=sys.stderr)

        # --- CurseForge ---
        if "curseforge" in platforms:
            cf_ids: List[int] = []
            cf_warnings: List[str] = []
            if cf_resolver is not None:
                cf_ids, cf_warnings = cf_resolver.resolve(art)
                for w in cf_warnings:
                    print(f"[CurseForge] WARN {tid}: {w}")
                if not cf_ids:
                    cf_status = "FAILED (no gameVersion IDs)"
                    failures.append(f"CurseForge {tid}: resolved empty gameVersions")

            if cf_status == "—":
                meta = {
                    "changelog": changelog_text,
                    "changelogType": "markdown",
                    "displayName": filename,
                    "gameVersions": cf_ids,
                    "releaseType": args.release_type,
                }
                if args.dry_run:
                    id_info = f"{len(cf_ids)} IDs" if cf_resolver is not None else "no token"
                    cf_status = f"DRY-RUN ({id_info})"
                    print(f"[CurseForge] DRY-RUN {tid}: {filename} -> gameVersions={cf_ids}")
                else:
                    try:
                        resp = curl_multipart_post(
                            f"https://minecraft.curseforge.com/api/projects/{project['curseforge_project_id']}/upload-file",
                            {"X-Api-Token": cf_token, "User-Agent": user_agent},
                            {"metadata": json.dumps(meta, ensure_ascii=False)},
                            jar_path,
                        )
                        url = f"https://www.curseforge.com/minecraft/mc-mods/{project['curseforge_slug']}/files/{resp['id']}"
                        cf_status = f"[Uploaded]({url})"
                        print(f"[CurseForge] OK {tid}: {url}")
                    except Exception as e:
                        cf_status = "FAILED"
                        failures.append(f"CurseForge {tid}: {e}")
                        print(f"[CurseForge] FAIL {tid}: {e}", file=sys.stderr)

        summary_rows.append(f"| `{tid}` | `{filename}` | {mr_status} | {cf_status} |")

    summary_md = "\n".join(summary_rows) + "\n"
    if args.summary_out:
        out = Path(args.summary_out)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(summary_md, encoding="utf-8")

    if failures:
        print("\nPublish completed with errors:", file=sys.stderr)
        for f in failures:
            print(f"  - {f}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
