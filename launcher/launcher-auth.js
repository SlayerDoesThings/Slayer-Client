// Reliable Client accounts: email + password or Google, through Firebase Authentication (free).
// Config: { apiKey, googleClientId, googleClientSecret } from app/auth-config.json or the launcher settings.
// Google sign-in opens the normal browser (PKCE + a one-time 127.0.0.1 callback), so the launcher never sees the Google password.
const http = require('http');
const crypto = require('crypto');

const IDT = 'https://identitytoolkit.googleapis.com/v1/accounts:';

async function post(url, body, form) {
  const r = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': form ? 'application/x-www-form-urlencoded' : 'application/json' },
    body: form ? new URLSearchParams(body).toString() : JSON.stringify(body),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(nice((j.error && (j.error.message || j.error)) || 'HTTP ' + r.status));
  return j;
}

function nice(code) {
  const c = String(code).split(' ')[0];
  return ({
    EMAIL_EXISTS: 'That email already has an account - sign in instead',
    EMAIL_NOT_FOUND: 'No account with that email',
    INVALID_PASSWORD: 'Wrong password',
    INVALID_LOGIN_CREDENTIALS: 'Wrong email or password',
    INVALID_EMAIL: 'That email doesn\'t look right',
    WEAK_PASSWORD: 'Password needs at least 6 characters',
    USER_DISABLED: 'This account was turned off',
    TOO_MANY_ATTEMPTS_TRY_LATER: 'Too many tries - wait a few minutes',
    OPERATION_NOT_ALLOWED: 'This sign-in type is off in the Firebase console (Authentication - Sign-in method)',
    API_KEY_INVALID: 'The Firebase API key is wrong',
    TOKEN_EXPIRED: 'Signed out - please sign in again',
    INVALID_REFRESH_TOKEN: 'Signed out - please sign in again',
    invalid_grant: 'Google sign-in expired - try again',
  })[c] || String(code);
}

function user(j, provider) {
  return {
    uid: j.localId || j.user_id,
    email: j.email || '',
    name: j.displayName || (j.email || '').split('@')[0],
    photo: j.photoUrl || '',
    verified: provider === 'google' ? true : !!j.emailVerified,
    provider: provider || 'password',
    idToken: j.idToken || j.id_token,
    refreshToken: j.refreshToken || j.refresh_token,
    expires: Date.now() + (Number(j.expiresIn || j.expires_in || 3600) - 60) * 1000,
  };
}

async function lookup(cfg, idToken) {
  const j = await post(IDT + 'lookup?key=' + cfg.apiKey, { idToken });
  return (j.users || [])[0] || {};
}

async function withInfo(cfg, u) {
  try {
    const x = await lookup(cfg, u.idToken);
    u.verified = u.provider === 'google' || !!x.emailVerified;
    u.name = x.displayName || u.name;
    u.photo = x.photoUrl || u.photo;
    u.email = x.email || u.email;
  } catch { /* keep what we have */ }
  return u;
}

async function signUp(cfg, email, password, name) {
  const j = await post(IDT + 'signUp?key=' + cfg.apiKey, { email, password, returnSecureToken: true });
  if (name) await post(IDT + 'update?key=' + cfg.apiKey, { idToken: j.idToken, displayName: name, returnSecureToken: false }).catch(() => {});
  await sendVerify(cfg, j.idToken).catch(() => {});
  return withInfo(cfg, user({ ...j, displayName: name }));
}

async function signIn(cfg, email, password) {
  const j = await post(IDT + 'signInWithPassword?key=' + cfg.apiKey, { email, password, returnSecureToken: true });
  return withInfo(cfg, user(j));
}

const sendVerify = (cfg, idToken) => post(IDT + 'sendOobCode?key=' + cfg.apiKey, { requestType: 'VERIFY_EMAIL', idToken });
const resetPassword = (cfg, email) => post(IDT + 'sendOobCode?key=' + cfg.apiKey, { requestType: 'PASSWORD_RESET', email });

async function refresh(cfg, refreshToken, provider) {
  const j = await post('https://securetoken.googleapis.com/v1/token?key=' + cfg.apiKey, { grant_type: 'refresh_token', refresh_token: refreshToken }, true);
  return withInfo(cfg, user(j, provider));
}

async function deleteAccount(cfg, idToken) {
  await post(IDT + 'delete?key=' + cfg.apiKey, { idToken });
}

// ---- Google: browser + loopback + PKCE, then trade the Google id_token for a Firebase account
function googleSignIn(cfg, openUrl, isCancelled) {
  if (!cfg.googleClientId) return Promise.reject(new Error('Google sign-in isn\'t set up yet (needs a Google OAuth client ID)'));
  const verifier = crypto.randomBytes(48).toString('base64url');
  const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
  const state = crypto.randomBytes(16).toString('hex');
  return new Promise((resolve, reject) => {
    let done = false;
    const finish = (err, val) => {
      if (done) return;
      done = true;
      clearInterval(tick);
      server.close();
      err ? reject(err) : resolve(val);
    };
    const page = (title, msg) => `<!doctype html><meta charset=utf-8><title>${title}</title><body style="background:#0b0712;color:#eee;font:16px system-ui;display:grid;place-items:center;height:100vh;margin:0"><div style="text-align:center"><h2 style="color:#c070ff">${title}</h2><p>${msg}</p></div>`;
    const server = http.createServer(async (req, res) => {
      const u = new URL(req.url, 'http://127.0.0.1');
      if (u.pathname !== '/callback') { res.writeHead(404); return res.end(); }
      const code = u.searchParams.get('code');
      if (u.searchParams.get('state') !== state || !code) {
        res.writeHead(400, { 'Content-Type': 'text/html' });
        res.end(page('Sign-in cancelled', 'You can close this tab.'));
        return finish(new Error(u.searchParams.get('error') === 'access_denied' ? 'Google sign-in cancelled' : 'Google sign-in failed'));
      }
      res.writeHead(200, { 'Content-Type': 'text/html' });
      res.end(page('Signed in to Reliable Client', 'You can close this tab and go back to the launcher.'));
      try {
        const redirect = `http://127.0.0.1:${server.address().port}/callback`;
        const tok = await post('https://oauth2.googleapis.com/token', {
          code, code_verifier: verifier, client_id: cfg.googleClientId, client_secret: cfg.googleClientSecret || '',
          redirect_uri: redirect, grant_type: 'authorization_code',
        }, true);
        const j = await post(IDT + 'signInWithIdp?key=' + cfg.apiKey, {
          postBody: 'id_token=' + encodeURIComponent(tok.id_token) + '&providerId=google.com',
          requestUri: 'http://localhost', returnSecureToken: true, returnIdpCredential: true,
        });
        finish(null, await withInfo(cfg, user(j, 'google')));
      } catch (e) {
        finish(e);
      }
    });
    const tick = setInterval(() => isCancelled() && finish(new Error('Google sign-in cancelled')), 500);
    setTimeout(() => finish(new Error('Google sign-in timed out')), 5 * 60 * 1000);
    server.listen(0, '127.0.0.1', () => {
      const redirect = `http://127.0.0.1:${server.address().port}/callback`;
      openUrl('https://accounts.google.com/o/oauth2/v2/auth?' + new URLSearchParams({
        client_id: cfg.googleClientId, redirect_uri: redirect, response_type: 'code', scope: 'openid email profile',
        code_challenge: challenge, code_challenge_method: 'S256', state, prompt: 'select_account',
      }));
    });
  });
}

// ---- Roles (Firestore users/{uid}.role): player (everyone), tester, developer. Only Developers can change roles.
const OWNERS = ['notslayerdemon@outlook.com', 'reliableclientsupport@gmail.com'];
const ROLES = ['player', 'tester', 'developer'];
async function getRole(cfg, u) {
  const base = `https://firestore.googleapis.com/v1/projects/${cfg.projectId || 'reliable-client'}/databases/(default)/documents/users`;
  const H = { Authorization: 'Bearer ' + u.idToken, 'Content-Type': 'application/json' };
  let r = await fetch(base + '/' + u.uid, { headers: H });
  if (r.status === 404) {
    const owner = OWNERS.includes((u.email || '').toLowerCase()) && u.verified;
    const fields = { email: { stringValue: u.email || '' }, name: { stringValue: u.name || '' }, photo: { stringValue: u.photo || '' }, role: { stringValue: owner ? 'developer' : 'player' } };
    await fetch(base + '?documentId=' + encodeURIComponent(u.uid), { method: 'POST', headers: H, body: JSON.stringify({ fields }) });
    r = await fetch(base + '/' + u.uid, { headers: H });
  }
  if (!r.ok) return 'player';
  const j = await r.json();
  const role = j.fields && j.fields.role && j.fields.role.stringValue;
  return ROLES.includes(role) ? role : 'player';
}

module.exports = { getRole, signUp, signIn, sendVerify, resetPassword, refresh, deleteAccount, googleSignIn, lookup };
