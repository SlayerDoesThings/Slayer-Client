/* Reliable Client website sign-in. Email + password go straight to Firebase (Google); the site only gets the ID token. */
(() => {
  accountPage();
  const form = document.getElementById('authForm');
  if (!form) return;
  const KEY = form.dataset.key;
  const IDT = 'https://identitytoolkit.googleapis.com/v1/accounts:';
  const msg = document.getElementById('authMsg');
  const go = document.getElementById('authGo');
  let mode = form.dataset.mode === 'up' ? 'up' : 'in';

  const NICE = {
    EMAIL_EXISTS: 'That email already has an account - sign in instead.',
    EMAIL_NOT_FOUND: 'No account with that email.',
    INVALID_PASSWORD: 'Wrong password.',
    INVALID_LOGIN_CREDENTIALS: 'Wrong email or password.',
    INVALID_EMAIL: "That email doesn't look right.",
    WEAK_PASSWORD: 'Password needs at least 6 characters.',
    USER_DISABLED: 'This account was turned off.',
    TOO_MANY_ATTEMPTS_TRY_LATER: 'Too many tries - wait a few minutes.',
    MISSING_PASSWORD: 'Type your password.',
  };
  const say = (text, kind) => { msg.textContent = text; msg.className = 'note ' + (kind || ''); msg.hidden = !text; };

  async function idt(action, body) {
    const r = await fetch(IDT + action + '?key=' + encodeURIComponent(KEY), {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) {
      const code = String((j.error && j.error.message) || 'HTTP ' + r.status).split(' ')[0];
      throw new Error(NICE[code] || code);
    }
    return j;
  }

  function setMode(m) {
    mode = m;
    document.getElementById('authTitle').textContent = m === 'up' ? 'Make an account' : 'Sign in';
    go.textContent = m === 'up' ? 'Make account' : 'Sign in';
    form.querySelector('.up-only').hidden = m !== 'up';
    document.getElementById('authReset').hidden = m === 'up';
    document.getElementById('authSwap').textContent = m === 'up' ? 'I already have an account' : 'New here? Make an account';
    form.password.autocomplete = m === 'up' ? 'new-password' : 'current-password';
    say('');
  }
  document.getElementById('authSwap').addEventListener('click', () => setMode(mode === 'up' ? 'in' : 'up'));

  document.getElementById('authReset').addEventListener('click', async () => {
    const email = form.email.value.trim();
    if (!email) return say('Type your email first, then press "Forgot password?".', 'warn');
    try { await idt('sendOobCode', { requestType: 'PASSWORD_RESET', email }); say('Sent - check your email for a reset link.', 'ok'); }
    catch (e) { say(e.message, 'bad'); }
  });

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const email = form.email.value.trim(), password = form.password.value, name = form.name.value.trim();
    if (!email || !password) return say('Fill in your email and password.', 'warn');
    go.disabled = true; say(mode === 'up' ? 'Making your account...' : 'Signing in...');
    try {
      let j;
      if (mode === 'up') {
        j = await idt('signUp', { email, password, returnSecureToken: true });
        if (name) await idt('update', { idToken: j.idToken, displayName: name, returnSecureToken: false }).catch(() => {});
        await idt('sendOobCode', { requestType: 'VERIFY_EMAIL', idToken: j.idToken }).catch(() => {});
      } else {
        j = await idt('signInWithPassword', { email, password, returnSecureToken: true });
      }
      const r = await fetch('/auth/session', {
        method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ idToken: j.idToken }),
      });
      const s = await r.json().catch(() => ({}));
      if (!r.ok || !s.ok) throw new Error(s.error || 'Something went wrong - try again.');
      // kept for about an hour in this tab only, so the account page can resend the verification email
      try { sessionStorage.setItem('rc.idt', JSON.stringify({ t: j.idToken, e: email, at: Date.now() })); } catch (_) {}
      say('Welcome, ' + s.name + '!', 'ok');
      location.href = form.dataset.next || '/account';
    } catch (err) {
      say(err.message, 'bad');
      go.disabled = false;
    }
  });
})();

/* Account page: "Resend verification email" for accounts whose email isn't verified yet. */
function accountPage() {
  const box = document.getElementById('verifyBox');
  const out = document.getElementById('signoutForm');
  if (out) out.addEventListener('submit', () => { try { sessionStorage.removeItem('rc.idt'); } catch (_) {} });
  if (!box) return;
  const KEY = box.dataset.key, EMAIL = box.dataset.email;
  const IDT = 'https://identitytoolkit.googleapis.com/v1/accounts:';
  const btn = document.getElementById('verifyBtn'), pw = document.getElementById('verifyPw');
  const msg = document.getElementById('verifyMsg');
  const say = (t, k) => { msg.textContent = t; msg.className = 'note ' + (k || ''); msg.hidden = !t; };
  const NICE = { TOO_MANY_ATTEMPTS_TRY_LATER: 'Too many emails sent - wait a few minutes and try again.',
    INVALID_LOGIN_CREDENTIALS: 'Wrong password.', INVALID_PASSWORD: 'Wrong password.', INVALID_ID_TOKEN: 'Sign-in ran out - type your password.' };
  async function idt(action, body) {
    const r = await fetch(IDT + action + '?key=' + encodeURIComponent(KEY), { method: 'POST',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) { const c = String((j.error && j.error.message) || r.status).split(' ')[0]; throw new Error(NICE[c] || c); }
    return j;
  }
  function savedToken() {
    try {
      const s = JSON.parse(sessionStorage.getItem('rc.idt') || 'null');
      if (s && s.e === EMAIL && Date.now() - s.at < 50 * 60 * 1000) return s.t;
    } catch (_) {}
    return null;
  }
  // ask Google again whether the email is verified now, and tell the website (it only checks at sign-in)
  async function freshToken(askPassword) {
    let token = savedToken();
    if (token) return token;
    if (!askPassword) return null;
    if (pw.hidden) { pw.hidden = false; pw.focus(); say('Type your password, then press the button again.'); return null; }
    if (!pw.value) { pw.focus(); say('Type your password first.', 'warn'); return null; }
    const j = await idt('signInWithPassword', { email: EMAIL, password: pw.value, returnSecureToken: true });
    pw.value = ''; pw.hidden = true;
    try { sessionStorage.setItem('rc.idt', JSON.stringify({ t: j.idToken, e: EMAIL, at: Date.now() })); } catch (_) {}
    return j.idToken;
  }
  async function recheck(askPassword) {
    const token = await freshToken(askPassword);
    if (!token) return false;
    const r = await fetch('/auth/session', { method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ idToken: token }) });
    const s = await r.json().catch(() => ({}));
    if (r.status === 401) { try { sessionStorage.removeItem('rc.idt'); } catch (_) {} if (askPassword) { pw.hidden = false; say('Sign-in ran out - type your password.', 'warn'); } return false; }
    if (s.verified) { say('Verified! Updating your account...', 'ok'); setTimeout(() => location.reload(), 700); return true; }
    if (askPassword) say("Google says it isn't verified yet. Open the newest email and click its link, then try again.", 'warn');
    return false;
  }
  const check = document.getElementById('verifyCheck');
  check.addEventListener('click', async () => {
    check.disabled = true;
    try { await recheck(true); } catch (e) { say(e.message, 'bad'); } finally { check.disabled = false; }
  });
  recheck(false).catch(() => {}); // quiet check when the page opens

  let cooldown = 0;
  btn.addEventListener('click', async () => {
    if (Date.now() < cooldown) return say('Already sent - check your inbox and spam folder.', 'warn');
    let token = savedToken();
    btn.disabled = true;
    try {
      if (!token) {
        if (pw.hidden) { pw.hidden = false; pw.focus(); say('Type your password, then press the button again.'); return; }
        if (!pw.value) { pw.focus(); return say('Type your password first.', 'warn'); }
        const j = await idt('signInWithPassword', { email: EMAIL, password: pw.value, returnSecureToken: true });
        token = j.idToken; pw.value = '';
        try { sessionStorage.setItem('rc.idt', JSON.stringify({ t: token, e: EMAIL, at: Date.now() })); } catch (_) {}
      }
      say('Sending...');
      await idt('sendOobCode', { requestType: 'VERIFY_EMAIL', idToken: token });
      pw.hidden = true; cooldown = Date.now() + 60000;
      say('Sent to ' + EMAIL + '. Click the link in it, then sign out and in again here.', 'ok');
    } catch (e) {
      if (/INVALID_ID_TOKEN|TOKEN_EXPIRED|ran out/.test(e.message)) { try { sessionStorage.removeItem('rc.idt'); } catch (_) {} pw.hidden = false; }
      say(e.message, 'bad');
    } finally { btn.disabled = false; }
  });
  pw.addEventListener('keydown', (e) => { if (e.key === 'Enter') (savedToken() ? btn : check).click(); });
}
