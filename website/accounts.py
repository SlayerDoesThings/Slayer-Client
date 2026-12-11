"""Sign-in and roles for the Reliable Client website.

Same accounts as the launcher (Firebase Authentication, project "reliable-client") and the same roles
(Firestore users/{uid}.role): player, tester, developer. Anyone who isn't signed in is a guest.

How sign-in works:
  1. The sign-in page sends the email + password straight to Google (Firebase) from the browser,
     so this server never sees the password.
  2. The browser gives this server the Firebase ID token. The server checks it with Google,
     reads the role from Firestore, and keeps {uid, name, email, role} in a signed session cookie.
The role is read when you sign in. Sessions last SESSION_HOURS; a role change (made in the launcher)
shows up the next time that person signs in.

Private settings live in ~/.reliable-site.json on PythonAnywhere (never in git):
  {"firebase_api_key": "...", "project_id": "reliable-client", "secret_key": "<made automatically>"}
"""
import json
import os
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request
from functools import wraps

from flask import abort, g, redirect, render_template, request, session, url_for

CONFIG_FILE = os.path.expanduser("~/.reliable-site.json")
ROLES = ["guest", "player", "tester", "developer"]          # each role can see everything the roles before it can
ROLE_NAMES = {"guest": "Guest", "player": "Player", "tester": "Tester", "developer": "Developer"}
OWNERS = {"notslayerdemon@outlook.com", "reliableclientsupport@gmail.com"}   # same list as the launcher
SESSION_HOURS = 8


def load_config():
    """Reads ~/.reliable-site.json and adds a random secret_key the first time (file is private to this account)."""
    try:
        with open(CONFIG_FILE, encoding="utf-8") as f:
            cfg = json.load(f)
    except (OSError, ValueError):
        cfg = {}
    if not cfg.get("secret_key"):
        cfg["secret_key"] = secrets.token_hex(32)
        try:
            fd = os.open(CONFIG_FILE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
            with os.fdopen(fd, "w", encoding="utf-8") as f:
                json.dump(cfg, f, indent=2)
        except OSError:
            pass
    cfg.setdefault("project_id", "reliable-client")
    return cfg


CFG = load_config()


def _http(url, body=None, headers=None, timeout=10):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json", **(headers or {})},
                                 method="POST" if data is not None else "GET")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read() or b"{}")
        except ValueError:
            return e.code, {}


def check_token(id_token):
    """Asks Google whether this Firebase ID token is real and current. Returns the account or None."""
    key = CFG.get("firebase_api_key")
    if not key or not id_token or len(id_token) > 4096:
        return None
    code, j = _http("https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=" + urllib.parse.quote(key),
                    {"idToken": id_token})
    users = j.get("users") if code == 200 else None
    if not users:
        return None
    u = users[0]
    google = any(p.get("providerId") == "google.com" for p in u.get("providerUserInfo", []))
    return {"uid": u.get("localId"), "email": (u.get("email") or "").lower(),
            "name": u.get("displayName") or (u.get("email") or "").split("@")[0],
            "verified": bool(u.get("emailVerified")) or google}


def read_role(acct, id_token):
    """Role from Firestore users/{uid} (read with the person's own token, like the launcher does)."""
    if acct["verified"] and acct["email"] in OWNERS:
        return "developer"
    url = (f"https://firestore.googleapis.com/v1/projects/{CFG['project_id']}/databases/(default)/documents/users/"
           + urllib.parse.quote(acct["uid"]))
    code, j = _http(url, headers={"Authorization": "Bearer " + id_token})
    role = ((j.get("fields") or {}).get("role") or {}).get("stringValue") if code == 200 else None
    return role if role in ("player", "tester", "developer") else "player"


# ---------------------------------------------------------------- who is looking at the page
def current():
    """The signed-in person for this request, or a guest."""
    s = session.get("acct")
    if s and time.time() - s.get("at", 0) < SESSION_HOURS * 3600:
        return s
    if s:
        session.pop("acct", None)
    return {"role": "guest", "name": "Guest"}


def level(role):
    return ROLES.index(role) if role in ROLES else 0


def can(role_needed, who=None):
    return level((who or current())["role"]) >= level(role_needed)


def requires(role_needed):
    """Page decorator: only this role and higher. Guests are sent to sign in; others see a 'not for you' page."""
    def deco(fn):
        @wraps(fn)
        def inner(*a, **kw):
            who = current()
            if who["role"] == "guest" and role_needed != "guest":
                return redirect(url_for("signin", next=request.path))
            if not can(role_needed, who):
                return render_template("denied.html", need=ROLE_NAMES[role_needed]), 403
            return fn(*a, **kw)
        return inner
    return deco


def guests_only(fn):
    @wraps(fn)
    def inner(*a, **kw):
        if current()["role"] != "guest":
            return redirect(url_for("account"))
        return fn(*a, **kw)
    return inner


def csrf_token():
    if "csrf" not in session:
        session["csrf"] = secrets.token_urlsafe(24)
    return session["csrf"]


def check_csrf():
    sent = request.headers.get("X-CSRF") or request.form.get("csrf")
    if not sent or not secrets.compare_digest(sent, session.get("csrf", "")):
        abort(403)


def start_session(id_token):
    acct = check_token(id_token)
    if not acct:
        return None
    role = read_role(acct, id_token)
    session.clear()
    session.permanent = True
    session["acct"] = {"uid": acct["uid"], "email": acct["email"], "name": acct["name"], "verified": acct["verified"],
                       "role": role, "at": time.time()}
    csrf_token()
    return session["acct"]


def init_app(app):
    from datetime import timedelta
    app.secret_key = CFG["secret_key"]
    app.config.update(SESSION_COOKIE_SECURE=not app.debug, SESSION_COOKIE_HTTPONLY=True, SESSION_COOKIE_SAMESITE="Lax",
                      SESSION_COOKIE_NAME="rc_session", PERMANENT_SESSION_LIFETIME=timedelta(hours=SESSION_HOURS))

    @app.before_request
    def _who():
        g.who = current()

    @app.context_processor
    def _ctx():
        who = g.get("who") or current()
        return {"who": who, "role_name": ROLE_NAMES.get(who["role"], "Guest"), "can": lambda r: can(r, who),
                "csrf": csrf_token() if who["role"] != "guest" else "", "auth_ready": bool(CFG.get("firebase_api_key"))}
