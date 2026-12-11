"""Run where the new setup was built: adds it to data/versions.json (size, SHA-256, notes).
usage: add_release.py <setup.exe> <launcher version> <mod version> <source url> [note ...]"""
import hashlib, json, os, sys
from datetime import date

setup, ver, mod, source, *notes = sys.argv[1:]
path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "data", "versions.json")
data = json.load(open(path, encoding="utf-8"))
mc = next(m for m in data["minecraft"] if m["status"] == "current")
mc["releases"] = [r for r in mc["releases"] if r["version"] != ver]
mc["releases"].insert(0, {"version": ver, "mod": mod, "date": date.today().isoformat(), "size": os.path.getsize(setup),
                          "sha256": hashlib.sha256(open(setup, "rb").read()).hexdigest(), "source": source, "notes": notes})
json.dump(data, open(path, "w", encoding="utf-8"), indent=2)
print("added", ver, "for", mc["id"])
