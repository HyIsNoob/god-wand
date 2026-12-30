"""God Wand Modrinth uploader. Offline preview by default; upload is explicit."""
import argparse
import hashlib
import json
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

import release

API = "https://api.modrinth.com/v2"
PROJECT = "hWL0DErt"
FABRIC_API = "P7dR8mSH"


def request(route, token, data=None, content_type=None):
    headers = {"Authorization": token, "User-Agent": "GodWand-Release/1.0"}
    if content_type:
        headers["Content-Type"] = content_type
    req = urllib.request.Request(API + route, data=data, headers=headers)
    try:
        with urllib.request.build_opener(release.NoRedirect).open(req, timeout=180) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        detail = "Request rejected"
        try:
            payload = json.loads(error.read(16384))
            detail = str(payload.get("description", detail))
        except (OSError, ValueError):
            pass
        if token:
            detail = detail.replace(token, "[REDACTED]")
        raise RuntimeError(f"Modrinth HTTP {error.code}: {detail[:2000]}") from None
    except (OSError, ValueError):
        raise RuntimeError("Modrinth request did not complete. Check the project version list before retrying an upload.") from None


def prepare(current, release_type):
    _, entries = release.prepare(current, release_type)  # checks SHA256 and JAR metadata
    changes = release.changelog(current)
    output = []
    for (mc, loader, _), (path, _, curse) in zip(release.targets(current), entries):
        output.append((path, {
            "name": curse["displayName"], "version_number": f"{loader}-{mc}-{current}", "changelog": changes,
            "game_versions": [mc], "loaders": [loader], "version_type": release_type, "featured": False,
            "status": "listed", "project_id": PROJECT, "file_parts": ["file"], "primary_file": "file",
            "dependencies": [{"project_id": FABRIC_API, "dependency_type": "required"}] if loader == "fabric" else []}))
    return output


def multipart(path, data):
    boundary = "GodWand" + uuid.uuid4().hex
    body = (f'--{boundary}\r\nContent-Disposition: form-data; name="data"\r\n'
            'Content-Type: application/json\r\n\r\n').encode()
    body += json.dumps(data).encode("utf-8")
    body += (f'\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{path.name}"\r\n'
             'Content-Type: application/java-archive\r\n\r\n').encode()
    body += path.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    return body, "multipart/form-data; boundary=" + boundary


def published(token):
    versions = {}
    for item in request(f"/project/{PROJECT}/version", token):
        versions.setdefault(item["version_number"], []).append(item)
    return versions


def has_file(item, digest):
    return any(file["hashes"]["sha512"] == digest for file in item["files"])


def upload(entries, token):
    digests = {data["version_number"]: hashlib.sha512(path.read_bytes()).hexdigest() for path, data in entries}
    existing = published(token)
    for number, digest in digests.items():  # reject every conflict before the first POST
        if number in existing and not any(has_file(item, digest) for item in existing[number]):
            raise ValueError(f"{number} already exists on Modrinth with a different file. Nothing uploaded.")
    for path, data in entries:
        if data["version_number"] in existing:
            print(f"Already uploaded: {data['version_number']}")
            continue
        body, content_type = multipart(path, data)
        request("/version", token, body, content_type)
        print(f"Uploaded: {data['version_number']}")
    existing = published(token)
    for _, data in entries:
        number = data["version_number"]
        if not any(has_file(item, digests[number]) and item["loaders"] == data["loaders"]
                   and item["game_versions"] == data["game_versions"] for item in existing.get(number, [])):
            raise RuntimeError(f"Verification failed for {number}. Check the project version list.")
    print(f"Verified {len(entries)}/{len(entries)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--upload", action="store_true")
    action.add_argument("--dry-run", action="store_true", help="Offline preview (default)")
    parser.add_argument("--release-type", choices=("alpha", "beta", "release"), default="release")
    args = parser.parse_args()
    current = release.version()
    entries = prepare(current, args.release_type)
    print(f"God Wand {current} | Modrinth project {PROJECT} | {len(entries)} JARs")
    for path, data in entries:
        print(f"  {data['version_number']} | {path.name} | dependencies {data['dependencies']}")
    if not args.upload:
        print("DRY RUN: no network requests, no uploads. Changelog:")
        print(entries[0][1]["changelog"])
        return
    token = release.dotenv("MODRINTH_TOKEN").get("MODRINTH_TOKEN", "")
    if not token:
        raise ValueError("MODRINTH_TOKEN is missing from .env")
    upload(entries, token)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"Release stopped: {error}", file=sys.stderr)
        sys.exit(1)
