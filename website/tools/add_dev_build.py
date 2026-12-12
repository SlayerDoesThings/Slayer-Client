"""Adds a Reliable Client Build setup to the developers-only Builds page (run on PythonAnywhere).

    python3 add_dev_build.py ~/dev-builds/Reliable-Client-Build-Setup.exe 0.10.6 ["notes"]

Renames it to Reliable-Client-Build-Setup-<version>.exe in ~/dev-builds (never served publicly), records size + SHA-256
in ~/.reliable-site.json ("dev_builds"), and keeps only the newest setup on the server so the 512 MB disk stays
under half full. Older Builds stay listed as "in Google Drive" (the owner's Build launcher copies every Build into the
private Drive folder "Reliable Client Build - Developers only").
"""
import hashlib, json, os, re, sys
from datetime import date

DEV = os.path.expanduser("~/dev-builds")
CFG = os.path.expanduser("~/.reliable-site.json")
KEEP = 1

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
    for old in local[KEEP:]:
        p = os.path.join(DEV, old["file"])
        if os.path.exists(p):
            os.remove(p)
        old.pop("file", None)
        old["drive"] = True       # the copy in the Drive folder
    return builds[:12]


def _save(builds, cfg):
    cfg["dev_builds"] = builds
    tmp = CFG + ".tmp"
    with open(tmp, "w") as f:
        json.dump(cfg, f, indent=2)
    os.chmod(tmp, 0o600)
    os.replace(tmp, CFG)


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
