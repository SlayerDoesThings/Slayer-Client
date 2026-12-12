"""Reliable Client website (Flask) - runs on PythonAnywhere at reliabledeveloper.pythonanywhere.com.

This site is where the public setup lives. data/versions.json lists every public setup per Minecraft
version (size + SHA-256); tools/sync_releases.py stores the files in ~/releases, served at /files/...
The public launcher asks /api/latest for updates. Update everything: run ~/update-site.sh on PythonAnywhere.
"""
import json
import os
import re
import threading
from datetime import datetime, timezone

from flask import Flask, Response, abort, jsonify, redirect, render_template, request, send_from_directory, session, url_for

import accounts
from accounts import guests_only, requires

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, "data")
REPO = "SlayerDoesThings/Slayer-Client"
RELEASES = os.path.expanduser("~/releases")
DEV_BUILDS = os.path.expanduser("~/dev-builds")   # Reliable Client Build setups: private, never in git, never in static/

LINKS = {
    "discord": "https://discord.gg/Cb5YBtZjfT",
    "youtube": "https://www.youtube.com/@Not_SlayerDemon",
    "github": f"https://github.com/{REPO}",
}

app = Flask(__name__)
app.config["JSON_SORT_KEYS"] = False
accounts.init_app(app)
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


# ---------------------------------------------------------------- accounts + role pages
# Guest (not signed in) < Player (any account) < Tester < Developer. Higher roles see everything lower roles see.
@app.route("/signin")
@guests_only
def signin():
    nxt = request.args.get("next", "")
    return render_template("signin.html", next=nxt if nxt.startswith("/") and not nxt.startswith("//") else "",
                           api_key=accounts.CFG.get("firebase_api_key", ""), mode=request.args.get("mode", "in"))


@app.route("/auth/session", methods=["POST"])
def auth_session():
    """The sign-in page posts the Firebase ID token here; only same-site requests are accepted."""
    origin = request.headers.get("Origin", "").rstrip("/")
    if origin and origin not in ("https://" + request.host, "http://" + request.host):
        abort(403)
    body = request.get_json(silent=True) or {}
    acct = accounts.start_session(str(body.get("idToken", "")))
    if not acct:
        return jsonify(ok=False, error="Couldn't check that account - try again."), 401
    return jsonify(ok=True, role=acct["role"], name=acct["name"], verified=acct["verified"])


@app.route("/signout", methods=["POST"])
def signout():
    accounts.check_csrf()
    session.clear()
    return redirect(url_for("home"))


@app.route("/join")
@guests_only
def join():
    """Guests only: what you get with an account."""
    return render_template("join.html")


@app.route("/account")
@requires("player")
def account():
    return render_template("account.html", api_key=accounts.CFG.get("firebase_api_key", ""))


@app.route("/players")
@requires("player")
def players():
    return render_template("players.html", newest=(news() or [None])[0])


@app.route("/testers")
@requires("tester")
def testers():
    return render_template("testers.html", entries=news()[:3])


def _folder_size(path):
    total = 0
    for root, _dirs, names in os.walk(path):
        for n in names:
            try:
                total += os.path.getsize(os.path.join(root, n))
            except OSError:
                pass
    return total


@app.route("/dev")
@requires("developer")
def dev():
    files = []
    if os.path.isdir(RELEASES):
        for root, _dirs, names in os.walk(RELEASES):
            for n in sorted(names):
                p = os.path.join(root, n)
                files.append({"name": os.path.relpath(p, RELEASES), "size": os.path.getsize(p),
                              "date": datetime.fromtimestamp(os.path.getmtime(p), timezone.utc).strftime("%Y-%m-%d %H:%M")})
    home_dir = os.path.expanduser("~")
    used = _folder_size(home_dir)
    quota = 512 * 1048576
    head = ""
    try:
        with open(os.path.join(HERE, "..", ".git", "HEAD"), encoding="utf-8") as f:
            ref = f.read().strip()
        if ref.startswith("ref:"):
            with open(os.path.join(HERE, "..", ".git", ref[5:]), encoding="utf-8") as f:
                head = f.read().strip()[:7]
        else:
            head = ref[:7]
    except OSError:
        pass
    data = versions()
    return render_template("dev.html", builds=dev_builds(), files=files, used=used, quota=quota, pct=min(100, round(used * 100 / quota)),
                           st=stats(), mcs=data.get("minecraft", []), head=head, now=datetime.now(timezone.utc))


def dev_builds():
    """Reliable Client Build installers (developers only). Kept in the private ~/.reliable-site.json, never in git:
    "dev_builds": [{"version": "0.10.2", "drive_id": "...", "size": 101937063, "sha256": "...", "date": "2026-12-12"}]
    The files live in a private Google Drive folder, so the Drive link only opens for accounts the folder is shared with."""
    out = []
    for b in accounts.load_config().get("dev_builds", []):
        if not isinstance(b, dict) or not re.fullmatch(r"\d+\.\d+\.\d+", str(b.get("version", ""))):
            continue
        local = re.fullmatch(r"Reliable-Client-Build-Setup-\d+\.\d+\.\d+\.exe", str(b.get("file", ""))) \
            and os.path.isfile(os.path.join(DEV_BUILDS, b["file"]))
        if local or re.fullmatch(r"[A-Za-z0-9_-]{10,100}", str(b.get("drive_id", ""))):
            out.append({**b, "local": bool(local)})
    out.sort(key=lambda b: tuple(int(x) for x in b["version"].split(".")), reverse=True)
    return out


@app.route("/dev/build/<ver>")
@requires("developer")
def dev_build(ver):
    """Developers only: downloads that Build version (kept privately on this site; older ones may be on Drive)."""
    for b in dev_builds():
        if b["version"] == ver:
            if b["local"]:
                return send_from_directory(DEV_BUILDS, b["file"], as_attachment=True,
                                           download_name="Reliable-Client-Build-Setup.exe", max_age=0)
            return redirect("https://drive.google.com/file/d/" + b["drive_id"] + "/view")
    abort(404)


@app.route("/builds")
@requires("developer")
def builds_page():
    """Developers only: every Reliable Client Build version to download."""
    return render_template("builds.html", builds=dev_builds())


# ---------------------------------------------------------------- Build launcher updates (developers only)
def _dev_from_bearer():
    """The Build launcher sends its Firebase ID token; only verified developers get an answer."""
    h = request.headers.get("Authorization", "")
    if not h.startswith("Bearer "):
        return None
    tok = h[7:].strip()
    acct = accounts.check_token(tok)
    if not acct or not acct["verified"] or accounts.read_role(acct, tok) != "developer":
        return None
    return acct


def _sign(ver, exp):
    import hashlib
    import hmac
    key = accounts.CFG.get("secret_key", "").encode()
    return hmac.new(key, f"dev-build|{ver}|{exp}".encode(), hashlib.sha256).hexdigest()


@app.route("/api/dev/latest")
def api_dev_latest():
    """Newest Build setup for the Build launcher. Needs a developer's token; the download link works for 15 minutes."""
    if not _dev_from_bearer():
        return jsonify({"error": "developers only"}), 403
    local = [b for b in dev_builds() if b["local"]]
    if not local:
        return jsonify({"error": "no build yet"}), 404
    b = local[0]
    import time as _t
    exp = int(_t.time()) + 900
    url = url_for("api_dev_file", ver=b["version"], e=exp, s=_sign(b["version"], exp), _external=True, _scheme="https")
    resp = jsonify({"version": b["version"], "file": "Reliable-Client-Build-Setup.exe", "size": b.get("size"),
                    "sha256": b.get("sha256"), "date": b.get("date"), "notes": b.get("notes", ""), "url": url})
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.route("/api/dev/file/<ver>")
def api_dev_file(ver):
    """The Build setup itself, only with a fresh signed link from /api/dev/latest."""
    import hmac
    import time as _t
    try:
        exp = int(request.args.get("e", "0"))
    except ValueError:
        abort(403)
    sig = request.args.get("s", "")
    if exp < _t.time() or not hmac.compare_digest(sig, _sign(ver, exp)):
        abort(403)
    for b in dev_builds():
        if b["version"] == ver and b["local"]:
            return send_from_directory(DEV_BUILDS, b["file"], as_attachment=True,
                                       download_name="Reliable-Client-Build-Setup.exe", max_age=0)
    abort(404)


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


def g_who_signed_in():
    from flask import g
    return g.get("who", {}).get("role", "guest") != "guest"


@app.after_request
def headers(resp):
    resp.headers.setdefault("X-Content-Type-Options", "nosniff")
    resp.headers.setdefault("Referrer-Policy", "strict-origin-when-cross-origin")
    resp.headers.setdefault("X-Frame-Options", "DENY")
    resp.headers.setdefault("Content-Security-Policy",
                            "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
                            "connect-src 'self' https://identitytoolkit.googleapis.com; frame-ancestors 'none'; base-uri 'self'")
    if g_who_signed_in():
        resp.headers["Cache-Control"] = "private, no-store"
    if request.path.startswith("/static/"):
        resp.headers["Cache-Control"] = "public, max-age=86400"
    return resp


if __name__ == "__main__":
    app.run(debug=True, port=5000)
