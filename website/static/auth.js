/* Reliable Client website sign-in. Email + password go straight to Firebase (Google); the site only gets the ID token. */
(() => {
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
      say('Welcome, ' + s.name + '!', 'ok');
      location.href = form.dataset.next || '/account';
    } catch (err) {
      say(err.message, 'bad');
      go.disabled = false;
    }
  });
})();
