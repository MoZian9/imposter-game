#!/usr/bin/env python3
"""Publish the debug APK to the public release feed and prove it from outside.

One command, in this order:
  1. check the APK really is the version we think it is (aapt2 dump badging)
  2. replace the asset on the release tag
  3. upsert the row the app reads (imp_releases)
  4. signed-out check: imp_latest_release must return this version, and the URL it hands out
     must download a file with the same sha256

  python3 tools/publish.py --code 17 --name 0.1.17 --notes "..."           # publish
  python3 tools/publish.py --verify-only                                   # just check the feed
"""
import argparse
import hashlib
import json, time
import os
import subprocess
import sys
import urllib.error
import urllib.request

REF = "zqixfmdohlllpxvxknjm"
SUPABASE = f"https://{REF}.supabase.co"
REPO = "MoZian9/imposter-game"
TAG = "v0.1.0-debug"
ASSET = "imposter-debug.apk"
AAPT = "/downloads/android-sdk/build-tools/35.0.0/aapt2"
APK = "/downloads/imposter/app/build/outputs/apk/debug/app-debug.apk"
VAULT = "/home/sandbox/.vault"


def read(path):
    with open(path) as f:
        return f.read().strip()


def http(url, method="GET", data=None, headers=None, follow=True):
    req = urllib.request.Request(url, data=data, method=method, headers=headers or {})
    opener = urllib.request.build_opener(urllib.request.HTTPRedirectHandler()) if follow else urllib.request.build_opener()
    with opener.open(req, timeout=120) as r:
        return r.status, r.read()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def badging(path):
    out = subprocess.run([AAPT, "dump", "badging", path], capture_output=True, text=True).stdout
    line = out.splitlines()[0] if out else ""
    code = name = None
    for part in line.split():
        if part.startswith("versionCode="):
            code = int(part.split("=", 1)[1].strip("'"))
        if part.startswith("versionName="):
            name = part.split("=", 1)[1].strip("'")
    return code, name


def github_token():
    return read(os.path.join(VAULT, "github-token-for-on-accounting-mozian9-844d91", "password"))


def supabase_token():
    return read(os.path.join(VAULT, "supabase-access-token-mozian9-182a80", "password"))


def anon_key():
    return read("/tmp/anon.txt")


def sql(query):
    tok = supabase_token()
    body = json.dumps({"query": query}).encode()
    status, out = http(f"https://api.supabase.com/v1/projects/{REF}/database/query",
                       "POST", body, {"Authorization": f"Bearer {tok}", "Content-Type": "application/json"})
    return json.loads(out)


def replace_asset(apk):
    tok = github_token()
    gh = {"Authorization": f"Bearer {tok}", "Accept": "application/vnd.github+json", "User-Agent": "imposter-publish"}
    _, out = http(f"https://api.github.com/repos/{REPO}/releases/tags/{TAG}", headers=gh)
    rel = json.loads(out)
    for a in rel.get("assets", []):
        if a["name"] == ASSET:
            http(f"https://api.github.com/repos/{REPO}/releases/assets/{a['id']}", "DELETE", headers=gh)
            print(f"  removed old asset id {a['id']} ({a['size']} bytes)")
    with open(apk, "rb") as f:
        payload = f.read()
    up = {"Authorization": f"Bearer {tok}", "Content-Type": "application/vnd.android.package-archive", "User-Agent": "imposter-publish"}
    status, out = http(f"https://uploads.github.com/repos/{REPO}/releases/{rel['id']}/assets?name={ASSET}",
                       "POST", payload, up)
    asset = json.loads(out)
    print(f"  uploaded asset id {asset.get('id')} state={asset.get('state')} size={asset.get('size')}")
    return asset.get("browser_download_url")


def upload_named(apk, name):
    """Put a copy of this build on the release under its own name, for handing out one exact
    build to test with. The feed row and the main asset are left alone."""
    gh = {"Authorization": f"Bearer {github_token()}", "Accept": "application/vnd.github+json"}
    st, out = http(f"https://api.github.com/repos/{REPO}/releases/tags/{TAG}", headers=gh)
    rel = json.loads(out)
    for a in rel.get("assets", []):
        if a["name"] == name:
            http(f"https://api.github.com/repos/{REPO}/releases/assets/{a['id']}", "DELETE", headers=gh)
            print(f"  removed old {name} id {a['id']}")
    with open(apk, "rb") as f:
        body = f.read()
    status, out = http(
        f"https://uploads.github.com/repos/{REPO}/releases/{rel['id']}/assets?name={name}",
        "POST", body,
        {"Authorization": f"Bearer {github_token()}", "Content-Type": "application/vnd.android.package-archive"},
    )
    asset = json.loads(out)
    print(f"  uploaded {name} id {asset.get('id')} size={asset.get('size')}")
    return asset.get("browser_download_url")


def verify(expected_code=None):
    anon = anon_key()
    body = json.dumps({}).encode()
    status, out = http(f"{SUPABASE}/rest/v1/rpc/imp_latest_release", "POST", body,
                       {"apikey": anon, "Authorization": f"Bearer {anon}", "Content-Type": "application/json"})
    row = json.loads(out)
    print(f"  signed-out imp_latest_release -> HTTP {status}: version_code={row.get('version_code')} "
          f"name={row.get('version_name')} sha256={str(row.get('sha256'))[:16]}...")
    url = row.get("apk_url")
    if not url:
        print("  FAIL: no apk_url")
        return False
    # GitHub serves a replaced asset from a CDN that keeps the old bytes for a while, so the
    # check has to ask for the current copy; without this the check reads the previous build.
    sep = "&" if "?" in url else "?"
    status, data = http(f"{url}{sep}cb={int(time.time())}", headers={"User-Agent": "imposter-publish"})
    got = hashlib.sha256(data).hexdigest()
    ok = got == row.get("sha256")
    print(f"  downloaded {len(data)} bytes from the URL it handed out: sha256 {got[:16]}... "
          f"{'MATCHES' if ok else 'DOES NOT MATCH'} the row")
    if expected_code is not None and row.get("version_code") != expected_code:
        print(f"  FAIL: feed still says {row.get('version_code')}, expected {expected_code}")
        return False
    return ok



def lit(v):
    """A SQL string literal. json.dumps gives double quotes, which Postgres reads as an
    identifier, so the row was rejected with a 400 instead of being written."""
    return "'" + str(v).replace("'", "''") + "'"

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--code", type=int)
    ap.add_argument("--name")
    ap.add_argument("--notes", default="")
    ap.add_argument("--apk", default=APK)
    ap.add_argument("--verify-only", action="store_true")
    ap.add_argument("--keep-as", default=None,
                    help="upload this build under its own asset name too, without touching the feed")
    a = ap.parse_args()

    if a.verify_only:
        print("verifying the live feed, signed out:")
        sys.exit(0 if verify() else 1)

    code, name = badging(a.apk)
    if code != a.code or name != a.name:
        sys.exit(f"APK says versionCode={code} versionName={name}, refusing to publish {a.code}/{a.name}")
    digest = sha256_file(a.apk)
    size = os.path.getsize(a.apk)
    print(f"APK ok: versionCode={code} versionName={name} size={size} sha256={digest}")

    if a.keep_as:
        # A build handed out for one test: uploaded under its own name, the feed is not touched.
        kept = upload_named(a.apk, a.keep_as)
        print(f"  kept build URL: {kept}")
        return
    url = replace_asset(a.apk)
    print(f"  asset URL: {url}")

    row = sql(
        "insert into public.imp_releases (version_code, version_name, apk_url, sha256, notes) "
        f"values ({code}, {lit(name)}, {lit(url)}, {lit(digest)}, {lit(a.notes)}) "
        "on conflict (version_code) do update set version_name=excluded.version_name, apk_url=excluded.apk_url, "
        "sha256=excluded.sha256, notes=excluded.notes returning version_code;"
    )
    print(f"  imp_releases row: {row}")

    print("verifying the live feed, signed out:")
    sys.exit(0 if verify(code) else 1)


if __name__ == "__main__":
    main()
