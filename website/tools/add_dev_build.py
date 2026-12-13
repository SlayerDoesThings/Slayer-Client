"""Adds a Reliable Client Build setup to the developers-only Builds page (run on PythonAnywhere).

    python3 add_dev_build.py ~/dev-builds/Reliable-Client-Build-Setup.exe 0.10.6 ["notes"]

Renames it to Reliable-Client-Build-Setup-<version>.exe in ~/dev-builds (never served publicly), records size + SHA-256
in ~/.reliable-site.json ("dev_builds"). Every Build stays on the server. Only if the 512 MB disk would go over
75% are the oldest Builds (never the newest) removed from the server; they stay listed as copies in the private
Drive folder "Reliable Client Build - Developers only" (the owner's Build launcher copies every Build there).
Old public setups are kept off the server first (sync_releases.py keeps only the newest public setup).
"""
import hashlib, json, os, re, sys
from datetime import date

DEV = os.path.expanduser("~/dev-builds")
CFG = os.path.expanduser("~/.reliable-site.json")
QUOTA = 512 * 1024 * 1024
LIMIT = 0.75

def add(src, ver, notes=""):
    """Files a Build setup; returns a one-line summary. Raises ValueError on a bad version."""
    src = os.path.expanduser(src)
    if not re.fullmatch(r"\d+\.\d+\.\d+", ver):
        raise ValueError("version must look like 0.10.6")
    os.makedirs(DEV, exist_ok=True)
    os.chmod(DEV, 0o700)
    name = f"Reliable-Client-Build-Setup-{ver}.exe"
    dst = os.path.join(DEV, name)
    if os.path.abspath(src) != os.path.abspath(dst):
        os.replace(src, dst)
    os.chmod(dst, 0o600)
    h = hashlib.sha256()
    with open(dst, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    cfg = json.load(open(CFG))
    builds = [b for b in cfg.get("dev_builds", []) if b.get("version") != ver]
    builds.append({"version": ver, "file": name, "size": os.path.getsize(dst), "sha256": h.hexdigest(),
                   "date": date.today().isoformat(), "notes": notes})
    _save(_trim(builds), cfg)
    return (f"Build {ver} added ({os.path.getsize(dst)} bytes, sha256 {h.hexdigest()[:16]}...)")


def _trim(builds):
    builds.sort(key=lambda b: tuple(int(x) for x in b["version"].split(".")), reverse=True)
    # keep the newest KEEP local setups; older local files are deleted (they stay listed as Drive copies)
    local = [b for b in builds if b.get("file")]
    while len(local) > 1 and _disk_used() > LIMIT * QUOTA:
        old = local.pop()          # the oldest Build on the server
        p = os.path.join(DEV, old["file"])
        if os.path.exists(p):
            os.remove(p)
        old.pop("file", None)
        pt = old.pop("patch", None)
        if isinstance(pt, dict) and pt.get("file") and os.path.exists(os.path.join(DEV, pt["file"])):
            os.remove(os.path.join(DEV, pt["file"]))
        old["drive"] = True        # the copy in the Drive folder
    return builds


def _disk_used():
    total = 0
    for base, _dirs, files in os.walk(os.path.expanduser("~")):
        for f in files:
            try:
                total += os.lstat(os.path.join(base, f)).st_size
            except OSError:
                pass
    return total


def _save(builds, cfg):
    cfg["dev_builds"] = builds
    tmp = CFG + ".tmp"
    with open(tmp, "w") as f:
        json.dump(cfg, f, indent=2)
    os.chmod(tmp, 0o600)
    os.replace(tmp, CFG)


def add_patch(src, ver, electron, extras=""):
    """Files the small update (the launcher's app files only) that goes with an already-filed Build setup."""
    if not re.fullmatch(r"\d+\.\d+\.\d+", ver) or not re.fullmatch(r"\d+\.\d+\.\d+", electron or ""):
        raise ValueError("bad version")
    cfg = json.load(open(CFG))
    builds = [b for b in cfg.get("dev_builds", []) if isinstance(b, dict)]
    b = next((b for b in builds if b.get("version") == ver and b.get("file")), None)
    if not b:
        raise ValueError("no Build " + ver + " on the server")
    name = f"Reliable-Client-Build-Patch-{ver}.bin"
    dst = os.path.join(DEV, name)
    os.replace(src, dst)
    os.chmod(dst, 0o600)
    h = hashlib.sha256()
    with open(dst, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    b["patch"] = {"file": name, "size": os.path.getsize(dst), "sha256": h.hexdigest(), "electron": electron, "extras": extras or ""}
    _save(builds, cfg)
    return f"Build {ver} small update added ({b['patch']['size']} bytes)"


def trim():
    """Applies the keep-only-the-newest rule to Builds already on the server."""
    cfg = json.load(open(CFG))
    _save(_trim([b for b in cfg.get("dev_builds", []) if isinstance(b, dict)]), cfg)
    return "kept: " + ", ".join(b["version"] + (" (server)" if b.get("file") else " (Drive)") for b in cfg["dev_builds"])


if __name__ == "__main__":
    if sys.argv[1:] == ["--trim"]:
        print(trim())
        sys.exit()
    print(add(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else ""))
