"""Reliable Client website (Flask) - runs on PythonAnywhere at reliabledeveloper.pythonanywhere.com.

The installer itself stays on GitHub (downloads/Reliable-Client-Setup.exe), next to latest.json, which says
which version is newest. This site reads latest.json, shows the version, counts downloads and sends people on.
Update the site:  cd ~/Slayer-Client && git pull   then press Reload on the PythonAnywhere Web tab.
"""
import json
import os
import threading
import time
import urllib.request
from datetime import datetime, timezone

from flask import Flask, Response, abort, jsonify, redirect, render_template, request, url_for

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
REPO = "SlayerDoesThings/Slayer-Client"

LINKS = {
    "download": f"https://github.com/{REPO}/raw/main/downloads/Reliable-Client-Setup.exe",
    "latest": f"https://raw.githubusercontent.com/{REPO}/main/downloads/latest.json",
    "discord": "https://discord.gg/Cb5YBtZjfT",
    "youtube": "https://www.youtube.com/@Not_SlayerDemon",
    "github": f"https://github.com/{REPO}",
}

app = Flask(__name__)
app.config["JSON_SORT_KEYS"] = False
_lock = threading.Lock()
_cache = {"at": 0.0, "latest": None}


# ---------------------------------------------------------------- data
def _read_json(name, default):
    try:
        with open(os.path.join(DATA, name), encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return default


def latest():
    """Newest launcher version from GitHub, cached 10 minutes; falls back to the copy in data/."""
    now = time.time()
    if _cache["latest"] and now - _cache["at"] < 600:
        return _cache["latest"]
    info = None
    try:
        req = urllib.request.Request(LINKS["latest"] + f"?t={int(now)}", headers={"User-Agent": "reliable-site"})
        with urllib.request.urlopen(req, timeout=4) as r:
            info = json.loads(r.read().decode("utf-8")).get("launcher")
    except Exception:  # offline, rate limited or not allowed: use the saved copy
        info = None
    if not info:
        info = _read_json("latest.json", {}).get("launcher") or {"version": "0.10.1", "mod": "1.69", "size": 0}
    _cache.update(at=now, latest=info)
    return info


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
            "year": datetime.now().year}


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


@app.route("/download")
def download():
    count_download()
    return redirect(LINKS["download"], code=302)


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
    l = latest()
    return jsonify(version=l.get("version"), mod=l.get("mod"), size=l.get("size"), sha256=l.get("sha256"),
                   download=url_for("download", _external=True), notes=l.get("notes", ""))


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
    pages = ["home", "changelog", "faq"]
    body = "".join(f"<url><loc>{url_for(p, _external=True)}</loc></url>" for p in pages)
    return Response(f'<?xml version="1.0" encoding="UTF-8"?><urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">{body}</urlset>',
                    mimetype="application/xml")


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
