"""Run on PythonAnywhere (update-site.sh does it): makes sure every listed setup is stored on the site.

Each release in data/versions.json has a size and SHA-256. A missing setup is downloaded once from its
'source', checked against both, and saved to ~/releases/<minecraft>/Reliable-Client-Setup-<version>.exe,
which the site serves at /files/... . Only the newest `keep_files` setups are kept, to save disk space.
A release can also have a "patch": the launcher's app files only (a few MB), used for small updates when the
Electron version didn't change. It is stored next to the setup as Reliable-Client-Patch-<version>.bin.
"""
import hashlib
import json
import os
import sys
import urllib.request

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.expanduser("~/releases")


def main():
    data = json.load(open(os.path.join(HERE, "data", "versions.json"), encoding="utf-8"))
    keep = int(data.get("keep_files", 2))
    wanted = []
    for mc in data["minecraft"]:
        for r in mc["releases"]:
            if r.get("source") and r.get("sha256") and r.get("size"):  # older versions are listed only
                wanted.append((tuple(int(x) for x in r["version"].split(".")), r["version"], mc["id"], r))
    wanted.sort(reverse=True)
    wanted = wanted[:keep]
    keep_paths = {os.path.join(ROOT, mcid, f"Reliable-Client-Setup-{ver}.exe") for _d, ver, mcid, _r in wanted}
    keep_paths |= {os.path.join(ROOT, mcid, f"Reliable-Client-Patch-{ver}.bin") for _d, ver, mcid, r in wanted if _ok(r.get("patch"))}
    # remove old setups (and half-finished downloads) FIRST, so a new one fits on the small free disk
    for base, _dirs, files in os.walk(ROOT):
        for f in files:
            p = os.path.join(base, f)
            if p not in keep_paths:
                os.remove(p)
                print("removed old", p)
    for _d, ver, mcid, r in wanted:
        fetch(os.path.join(ROOT, mcid, f"Reliable-Client-Setup-{ver}.exe"), r, f"{mcid} {ver}")
        if _ok(r.get("patch")):
            fetch(os.path.join(ROOT, mcid, f"Reliable-Client-Patch-{ver}.bin"), r["patch"], f"{mcid} {ver} patch")


def _ok(p):
    return isinstance(p, dict) and p.get("source") and p.get("sha256") and p.get("size")


def fetch(path, r, label):
    """Downloads r['source'] to path once, checked against r['size'] and r['sha256']."""
    if os.path.exists(path) and os.path.getsize(path) == r["size"]:
        print("ok      ", label)
        return
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".part"
    print("download", label, "...", flush=True)
    h = hashlib.sha256()
    got = 0
    with urllib.request.urlopen(urllib.request.Request(r["source"], headers={"User-Agent": "reliable-site"}), timeout=600) as src, open(tmp, "wb") as out:
        while True:
            chunk = src.read(1 << 20)
            if not chunk:
                break
            got += len(chunk)
            if got > r["size"]:
                break
            h.update(chunk)
            out.write(chunk)
    if got != r["size"] or h.hexdigest() != r["sha256"].lower():
        os.remove(tmp)
        print("  FAILED: size or SHA-256 does not match - not published", file=sys.stderr)
        return
    os.replace(tmp, path)
    print("  stored", path)


if __name__ == "__main__":
    main()
