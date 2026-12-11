"""Reliable Client website (Flask) - runs on PythonAnywhere at reliabledeveloper.pythonanywhere.com.

This site is where the public setup lives. data/versions.json lists every public setup per Minecraft
version (size + SHA-256); tools/sync_releases.py stores the files in ~/releases, served at /files/...
The public launcher asks /api/latest for updates. Update everything: run ~/update-site.sh on PythonAnywhere.
"""
import json
import os
import threading
from datetime import datetime, timezone

from flask import Flask, Response, abort, jsonify, redirect, render_template, request, send_from_directory, url_for

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
REPO = "SlayerDoesThings/Slayer-Client"
RELEASES = os.path.expanduser("~/releases")

LINKS = {
    "discord": "https://discord.gg/Cb5YBtZjfT",
    "youtube": "https://www.youtube.com/@Not_SlayerDemon",
    "github": f"https://github.com/{REPO}",
}

app = Flask(__name__)
app.config["JSON_SORT_KEYS"] = False
_lock = threading.Lock()


# ---------------------------------------------------------------- data
def _read_json(name, default):
    try:
        with open(os.path.join(DATA, name), encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return default


def versions():
    """data/versions.json, newest release first in every Minecraft version, with 'hosted' set for stored files."""
    data = _read_json("versions.json", {"minecraft": []})
    for mc in data.get("minecraft", []):
        mc["releases"].sort(key=lambda r: tuple(int(x) for x in r["version"].split(".")), reverse=True)
        for r in mc["releases"]:
            r["file"] = f"{mc['id']}/Reliable-Client-Setup-{r['version']}.exe"
            r["hosted"] = os.path.exists(os.path.join(RELEASES, r["file"]))
    return data


def current_mc(mc_id=None):
    mcs = versions().get("minecraft", [])
    if mc_id:
        return next((m for m in mcs if m["id"] == mc_id), None)
    return next((m for m in mcs if m.get("status") == "current"), mcs[0] if mcs else None)


def latest(mc_id=None):
    """Newest public setup that is stored on this site, for one Minecraft version (the current one by default)."""
    mc = current_mc(mc_id)
    if not mc:
        return {}
    r = next((r for r in mc["releases"] if r["hosted"]), None) or (mc["releases"][0] if mc["releases"] else {})
    return dict(r, minecraft=mc["id"]) if r else {}


def news():
    entries = _read_json("news.json", [])
    out = []
    for e in entries:
        lines = []
        for raw in e.get("lines", []):
            kind = "add" if raw.startswith("+") else "del" if raw.startswith("-") else "fix"
            lines.append({"kind": kind, "text": raw.lstrip("+*- ").strip()})
        out.append({"version": e.get("version", ""), "title": e.get("title", ""), "lines": lines})
    return out


def stats():
    return _read_json("stats.json", {"downloads": 0, "since": datetime.now(timezone.utc).date().isoformat()})


def count_download():
    with _lock:
        s = stats()
        s["downloads"] = int(s.get("downloads", 0)) + 1
        s["last"] = datetime.now(timezone.utc).isoformat(timespec="seconds")
        tmp = os.path.join(DATA, "stats.json.tmp")
        try:
            os.makedirs(DATA, exist_ok=True)
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(s, f)
            os.replace(tmp, os.path.join(DATA, "stats.json"))
        except OSError:
            pass
        return s["downloads"]


def size_text(n):
    return f"{n / 1048576:.0f} MB" if n else ""


@app.context_processor
def globals_for_pages():
    l = latest()
    return {"links": LINKS, "ver": l.get("version", ""), "mod_ver": l.get("mod", ""), "size": size_text(l.get("size", 0)),
            "year": datetime.now().year, "size_text": size_text}


# ---------------------------------------------------------------- pages
@app.route("/")
def home():
    return render_template("index.html", newest=(news() or [None])[0], downloads=stats().get("downloads", 0))


@app.route("/changelog")
def changelog():
    return render_template("changelog.html", entries=news())


@app.route("/faq")
def faq():
    return render_template("faq.html")


@app.route("/versions")
def versions_page():
    data = versions()
    return render_template("versions.html", mcs=data.get("minecraft", []), newest=latest())


@app.route("/download")
def download():
    r = latest()
    if not r or not r.get("hosted"):
        return render_template("404.html", missing=True), 503
    count_download()
    return redirect(url_for("files", path=r["file"]), code=302)


@app.route("/download/<mc_id>/<ver>")
def download_version(mc_id, ver):
    mc = current_mc(mc_id)
    r = mc and next((r for r in mc["releases"] if r["version"] == ver), None)
    if not r:
        abort(404)
    if not r["hosted"]:
        return render_template("404.html", missing=True), 410
    count_download()
    return redirect(url_for("files", path=r["file"]), code=302)


@app.route("/files/<path:path>")
def files(path):
    """Normally the PythonAnywhere static mapping serves /files/ straight from ~/releases; this is the fallback."""
    return send_from_directory(RELEASES, path, as_attachment=True)


@app.route("/discord")
def discord():
    return redirect(LINKS["discord"], code=302)


@app.route("/youtube")
def youtube():
    return redirect(LINKS["youtube"], code=302)


@app.route("/github")
def github():
    return redirect(LINKS["github"], code=302)


# ---------------------------------------------------------------- small API (the launcher or Discord bots can use it)
@app.route("/api/latest")
def api_latest():
    """What the public launcher's Update button asks. ?mc=26.3 picks the Minecraft version."""
    l = latest(request.args.get("mc") or None)
    if not l or not l.get("hosted"):
        return jsonify(error="no public setup is stored yet"), 404
    resp = jsonify(minecraft=l["minecraft"], version=l["version"], mod=l.get("mod"), size=l["size"], sha256=l["sha256"],
                   file="Reliable-Client-Setup.exe", url=url_for("files", path=l["file"], _external=True, _scheme="https"),
                   date=l.get("date"), notes=l.get("notes", []))
    resp.headers["Cache-Control"] = "no-cache"
    return resp


@app.route("/api/versions")
def api_versions():
    out = []
    for mc in versions().get("minecraft", []):
        out.append({"minecraft": mc["id"], "status": mc.get("status"), "releases": [
            {k: r.get(k) for k in ("version", "mod", "date", "size", "sha256", "notes", "hosted")} for r in mc["releases"]]})
    return jsonify(out)


@app.route("/api/stats")
def api_stats():
    s = stats()
    return jsonify(downloads=s.get("downloads", 0), since=s.get("since"))


@app.route("/healthz")
def healthz():
    return "ok"


@app.route("/robots.txt")
def robots():
    return Response(f"User-agent: *\nAllow: /\nSitemap: {request.url_root}sitemap.xml\n", mimetype="text/plain")


@app.route("/sitemap.xml")
def sitemap():
    pages = ["home", "versions_page", "changelog", "faq"]
    body = "".join(f"<url><loc>{url_for(p, _external=True)}</loc></url>" for p in pages)
    return Response(f'<?xml version="1.0" encoding="UTF-8"?><urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">{body}</urlset>',
                    mimetype="application/xml")


@app.route("/latest.json")
def latest_json():
    """Same answer as /api/latest, at a short address."""
    return api_latest()


@app.errorhandler(404)
def not_found(_e):
    return render_template("404.html"), 404


@app.errorhandler(500)
def broken(_e):
    return render_template("404.html", broken=True), 500


@app.after_request
def headers(resp):
    resp.headers.setdefault("X-Content-Type-Options", "nosniff")
    resp.headers.setdefault("Referrer-Policy", "strict-origin-when-cross-origin")
    resp.headers.setdefault("X-Frame-Options", "DENY")
    resp.headers.setdefault("Content-Security-Policy",
                            "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
                            "connect-src 'self'; frame-ancestors 'none'; base-uri 'self'")
    if request.path.startswith("/static/"):
        resp.headers["Cache-Control"] = "public, max-age=86400"
    return resp


if __name__ == "__main__":
    app.run(debug=True, port=5000)
