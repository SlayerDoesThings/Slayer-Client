/* Reliable Client Launcher - page logic */
const S = window.slayer;
const $ = (s) => document.querySelector(s);
const $$ = (s) => [...document.querySelectorAll(s)];
const esc = (t) => String(t).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

let settings = {};
let news = [];

// ------------------------------------------------------------ background: drifting purple cubes
(function background() {
  const c = $('#bg');
  const g = c.getContext('2d');
  let w, h, cubes;
  const dpr = Math.min(2, window.devicePixelRatio || 1);
  function resize() {
    w = c.width = innerWidth * dpr;
    h = c.height = innerHeight * dpr;
    cubes = Array.from({ length: 34 }, () => spawn(true));
  }
  function spawn(anywhere) {
    const z = Math.random();
    return {
      x: Math.random() * w,
      y: anywhere ? Math.random() * h : h + 80 * dpr,
      s: (10 + z * 34) * dpr,
      v: (0.12 + z * 0.5) * dpr,
      a: 0.08 + z * 0.4,
      r: 0.45 + Math.random() * 0.5,
      r0: 0,
      vr: (Math.random() - 0.5) * 0.002,
    };
  }
  function cube(x, y, s, a, r) {
    const dx = Math.cos(r) * s, dy = Math.sin(r) * s * 0.5;
    const top = [[x, y - s * 0.55], [x + dx, y - s * 0.55 + dy], [x, y - s * 0.55 + 2 * dy], [x - dx, y - s * 0.55 + dy]];
    const poly = (pts, fill) => { g.beginPath(); pts.forEach(([px, py], i) => (i ? g.lineTo(px, py) : g.moveTo(px, py))); g.closePath(); g.fillStyle = fill; g.fill(); };
    poly(top, `rgba(199,125,255,${a})`);
    poly([top[3], top[2], [top[2][0], top[2][1] + s], [top[3][0], top[3][1] + s]], `rgba(120,40,200,${a * 0.9})`);
    poly([top[2], top[1], [top[1][0], top[1][1] + s], [top[2][0], top[2][1] + s]], `rgba(60,10,110,${a})`);
  }
  let last = 0;
  function frame(t) {
    requestAnimationFrame(frame);
    if (document.hidden || t - last < 33) return;
    last = t;
    const grad = g.createRadialGradient(w * 0.32, h * 0.55, 0, w * 0.32, h * 0.55, Math.max(w, h) * 0.8);
    grad.addColorStop(0, '#1e0838');
    grad.addColorStop(0.5, '#0d0518');
    grad.addColorStop(1, '#050308');
    g.fillStyle = grad;
    g.fillRect(0, 0, w, h);
    // faint floor grid
    g.strokeStyle = 'rgba(160,32,240,0.07)';
    g.lineWidth = dpr;
    const step = 48 * dpr, off = (t / 60) % step;
    for (let y = h * 0.62 + off; y < h; y += step) { g.beginPath(); g.moveTo(0, y); g.lineTo(w, y); g.stroke(); }
    cubes.sort((a, b) => a.s - b.s);
    for (let i = 0; i < cubes.length; i++) {
      const q = cubes[i];
      q.y -= q.v; q.r += q.vr;
      if (q.r < 0.4 || q.r > 1.1) q.vr = -q.vr; // keep them looking like cubes
      if (q.y < -80 * dpr) cubes[i] = spawn(false);
      cube(q.x, q.y, q.s, q.a, q.r);
    }
  }
  addEventListener('resize', resize);
  resize();
  requestAnimationFrame(frame);
})();

// ------------------------------------------------------------ helpers
let toastTimer;
function toast(text, err) {
  const t = $('#toast');
  t.textContent = text;
  t.className = 'toast show' + (err ? ' err' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (t.className = 'toast' + (err ? ' err' : '')), err ? 7000 : 3500);
}

function lineClass(l) {
  return l.startsWith('+') ? 'add' : l.startsWith('-') ? 'del' : 'fix';
}
function lineText(l) {
  return esc(l.replace(/^[+*\-]\s*/, ''));
}

function go(page) {
  $$('.nav').forEach((n) => n.classList.toggle('active', n.dataset.page === page));
  $$('.page').forEach((p) => p.classList.toggle('active', p.id === 'page-' + page));
  if (page === 'servers') loadServers();
  if (page === 'mods') loadMods();
  if (page === 'logs') loadLogs();
}
$$('.nav').forEach((n) => n.addEventListener('click', () => go(n.dataset.page)));
$$('[data-goto]').forEach((n) => n.addEventListener('click', () => go(n.dataset.goto)));

$('#wmin').onclick = () => S.min();
$('#wmax').onclick = () => S.max();
$('#wclose').onclick = () => S.close();

// ------------------------------------------------------------ status
async function refreshStatus() {
  const st = await S.status();
  const rows = [];
  if (!st.mcDirOk) rows.push(['bad', 'Minecraft not found', 'start it once first']);
  rows.push(st.fabric ? ['ok', 'Fabric Loader', st.fabric.replace('fabric-loader-', '').replace('-' + '26.3', '')] : ['warn', 'Fabric Loader', 'installs on Play']);
  rows.push(st.fabricApi ? ['ok', 'Fabric API', 'ready'] : ['warn', 'Fabric API', 'installs on Play']);
  if (settings.modEnabled === false) rows.push(['warn', 'Reliable Client mod', 'off - turn on in Mods']);
  else if (st.installed && !st.updateReady) rows.push(['ok', 'Reliable Client', st.installed]);
  else if (st.updateReady) rows.push(['warn', 'Reliable Client', (st.installed || 'none') + ' → ' + st.available]);
  else rows.push(['warn', 'Reliable Client', 'builds on Play']);
  rows.push(st.launcherFound ? ['ok', 'Minecraft Launcher', 'found'] : ['bad', 'Minecraft Launcher', 'not found']);
  if (upd) {
    if (!upd.ok) rows.push(['warn', 'Updates', 'couldn\'t check']);
    else if (upd.launcher || upd.mod) rows.push(['warn', 'Updates', 'ready - press Update']);
    else rows.push(['ok', 'Updates', 'up to date']);
  }
  $('#checks').innerHTML = rows.map(([c, a, b]) => `<li class="${c}"><i></i><span>${esc(a)}</span><small>${esc(b)}</small></li>`).join('');
  $('#eyebrow').textContent = 'Minecraft 26.3 · Fabric' + (st.installed ? ' · Reliable Client ' + st.installed : '');
  return st;
}

// ------------------------------------------------------------ play
const playBtn = $('#play');
function setProgress(pct, text, kind) {
  $('#barFill').style.width = pct + '%';
  const p = $('#ptext');
  p.textContent = text;
  p.className = 'ptext' + (kind ? ' ' + kind : '');
}
S.on('progress', (d) => setProgress(d.pct, d.text));
S.on('log', (line) => {
  const log = $('#buildLog');
  log.textContent += line + '\n';
  log.scrollTop = log.scrollHeight;
  // show build steps under the Play button too
  const m = /^>>\s*(.+)/.exec(line) || /^\s{3}(.+)/.exec(line);
  if (m) setProgress(Math.min(95, parseFloat($('#barFill').style.width) || 20), m[1]);
});
S.on('game', (d) => {
  if (d.running) {
    setProgress(100, 'Minecraft is running - have fun! (Right Shift opens the menu)', 'good');
    return;
  }
  loadPlayer();
  if (d.crash) {
    setProgress(0, 'Minecraft crashed - the report is in Logs', 'err');
    $('#crashBadge').classList.add('on');
    toast('Minecraft crashed. Open Logs and press "Copy for Claude".', true);
    go('logs');
  } else {
    setProgress(100, 'Played for ' + fmtTime(d.played) + ' - see you next time!', 'good');
  }
});
S.on('locked', () => location.reload());

async function doPlay(server) {
  playBtn.classList.add('busy');
  $('.play-text').textContent = 'STARTING';
  setProgress(4, 'Getting ready...');
  const r = await S.play(server || $('#joinSelect').value);
  playBtn.classList.remove('busy');
  $('.play-text').textContent = 'PLAY';
  if (r.ok) {
    launchFx();
    setProgress(100, r.direct ? 'Minecraft is starting - it opens in a moment' + (server ? ' and joins ' + server : '')
      : 'Press PLAY in the Minecraft Launcher - the Reliable Client profile is selected' + (server ? ' (joins ' + server + ')' : ''), 'good');
  } else {
    setProgress(0, r.error, 'err');
    toast(r.error, true);
  }
  refreshStatus();
}
playBtn.onclick = () => doPlay();

async function doBuild() {
  $('#buildLog').textContent = '';
  [$('#buildBtn'), $('#buildBtn2')].forEach((b) => (b.disabled = true));
  setProgress(10, 'Building Reliable Client (first time takes a few minutes)...');
  toast('Building Reliable Client - the log is in Settings');
  const r = await S.build();
  [$('#buildBtn'), $('#buildBtn2')].forEach((b) => (b.disabled = false));
  if (r.ok) {
    setProgress(100, 'Reliable Client ' + (r.version || '') + ' is built and installed', 'good');
    toast('Reliable Client ' + (r.version || '') + ' installed');
  } else {
    setProgress(0, r.error, 'err');
    toast(r.error, true);
  }
  refreshStatus();
}
$('#buildBtn').onclick = doBuild;
$('#buildBtn2').onclick = doBuild;

// ------------------------------------------------------------ updates (GitHub)
let upd = null;
function paintUpdates() {
  const b = $('#updBtn');
  const parts = [];
  if (upd && upd.ok && upd.launcher) parts.push('launcher ' + upd.launcher.version);
  if (upd && upd.ok && upd.mod) parts.push('Reliable Client ' + upd.mod.version);
  b.classList.toggle('ready', parts.length > 0);
  $('#updLabel').textContent = parts.length ? 'Update ready' : 'Updates';
  b.title = parts.length ? 'New: ' + parts.join(' + ') : 'Check GitHub for updates';
  $('#updText').textContent = !upd ? 'Checks GitHub for a new launcher and a new Reliable Client.'
    : !upd.ok ? upd.error
    : parts.length ? 'New on GitHub: ' + parts.join(' + ') + '. Press Update at the top.'
    : 'Everything is up to date' + (upd.latestTag ? ' (newest release: ' + upd.latestTag + ')' : ' (no releases on GitHub yet)') + '.';
}
async function checkUpdates(quiet) {
  upd = await S.checkUpdates();
  paintUpdates();
  refreshStatus();
  if (!quiet) toast(!upd.ok ? upd.error : upd.launcher || upd.mod ? 'Update ready - press Update' : 'Everything is up to date', !upd.ok);
  return upd;
}
async function runUpdate() {
  const b = $('#updBtn');
  b.classList.add('working');
  $('#updLabel').textContent = 'Checking...';
  try {
    if (!upd || !upd.ok || !(upd.launcher || upd.mod)) {
      await checkUpdates(true);
      if (!upd.ok) return toast(upd.error, true);
      if (!upd.launcher && !upd.mod) return toast('Everything is up to date');
    }
    if (upd.mod) {
      $('#updLabel').textContent = 'Updating...';
      const r = await S.updateMod();
      if (!r.ok) return toast(r.error, true);
      if (r.version) { setProgress(100, 'Reliable Client ' + r.version + ' installed from GitHub', 'good'); toast('Reliable Client ' + r.version + ' installed'); }
    }
    if (upd.launcher) {
      const r = await S.updateLauncher(); // closes and reopens the launcher
      if (!r.ok) return toast(r.error, true);
    }
    await checkUpdates(true);
  } finally {
    b.classList.remove('working');
    paintUpdates();
  }
}
$('#updBtn').onclick = runUpdate;
$('#checkUpd').onclick = () => checkUpdates(false);
$('#openRepo').onclick = () => S.link('https://github.com/' + (settings.repo || '').replace(/^https?:\/\/github\.com\//i, ''));
$('#repo').onchange = async (e) => { await patch({ repo: e.target.value.trim() }); checkUpdates(false); };

// ------------------------------------------------------------ news
async function loadNews() {
  news = await S.news();
  const first = news[0];
  if (first) {
    $('#newsVer').textContent = first.version === 'Next' ? 'newest' : 'v' + first.version;
    $('#newsTitle').textContent = first.title;
    $('#newsLines').innerHTML = first.lines.slice(0, 14).map((l) => `<li class="${lineClass(l)}">${lineText(l)}</li>`).join('');
  }
  $('#newsAll').innerHTML = news.map((e) => `
    <div class="entry">
      <h3>${e.version === 'Next' ? 'Newest' : 'v' + esc(e.version)} ${e === first ? '<span class="tag">Latest</span>' : ''}</h3>
      <p>${esc(e.title)}</p>
      <ul class="lines">${e.lines.map((l) => `<li class="${lineClass(l)}">${lineText(l)}</li>`).join('')}</ul>
    </div>`).join('');
}

// ------------------------------------------------------------ servers
async function loadServers() {
  const list = await S.servers();
  const sel = $('#joinSelect');
  const keep = sel.value;
  sel.innerHTML = '<option value="">Don\'t join - main menu</option>' +
    list.map((s) => `<option value="${esc(s.ip)}">${esc(s.name)}</option>`).join('');
  const want = keep || settings.lastJoin || '';
  if (want && !list.some((s) => s.ip === want)) sel.insertAdjacentHTML('beforeend', `<option value="${esc(want)}">${esc(want)}</option>`);
  sel.value = want;
  const box = $('#serverList');
  if (!list.length) {
    box.innerHTML = '<div class="empty">No servers yet. Add some in Minecraft\'s Multiplayer menu, or type an address above.</div>';
    return;
  }
  box.innerHTML = list.map((s, i) => `
    <div class="server">
      ${s.icon ? `<img src="data:image/png;base64,${esc(s.icon)}" alt="">` : `<div class="noicon">${esc((s.name || '?')[0].toUpperCase())}</div>`}
      <div class="meta"><b>${esc(s.name)}</b><span>${esc(s.ip)}</span></div>
      <button class="primary" data-join="${i}">Play</button>
    </div>`).join('');
  box.querySelectorAll('[data-join]').forEach((b) => (b.onclick = () => { go('home'); doPlay(list[+b.dataset.join].ip); }));
}
$('#customJoin').onclick = () => {
  const ip = $('#customIp').value.trim();
  if (!ip) return toast('Type a server address first', true);
  go('home');
  doPlay(ip);
};

// ------------------------------------------------------------ mods
const MOD_ICON = '<svg viewBox="0 0 24 24"><path d="M12 2l9 5v10l-9 5-9-5V7z"/><path d="M3 7l9 5 9-5M12 12v10"/></svg>';
async function loadMods(list) {
  list = list || (await S.mods());
  const box = $('#modList');
  if (!list.length) {
    box.innerHTML = '<div class="empty">No mods yet - press Play and Reliable Client + Fabric API get installed.</div>';
    return;
  }
  list = list.filter((m) => !m.client); // the Reliable Client mod has its own card with a switch
  box.innerHTML = list.map((m) => `
    <div class="mod ${m.enabled ? '' : 'off'}">
      <div class="mi">${MOD_ICON}</div>
      <div class="meta"><b>${esc(m.name.replace(/\.jar$/i, ''))}</b><span>${(m.size / 1048576).toFixed(1)} MB</span></div>
      ${m.locked ? '<span class="tag">Needed</span>' : `<button class="switch ${m.enabled ? 'on' : ''}" data-file="${esc(m.file)}" title="On / off"></button>`}
    </div>`).join('');
  box.querySelectorAll('.switch').forEach((b) => (b.onclick = async () => {
    try { loadMods(await S.toggleMod(b.dataset.file)); } catch { toast('Close Minecraft first - that mod is in use', true); }
  }));
}
$('#openMods').onclick = () => S.openMods();

// ------------------------------------------------------------ settings
function paintSettings() {
  const ram = $('#ram');
  ram.value = settings.ramGb;
  ram.style.setProperty('--fill', ((settings.ramGb - 2) / 14) * 100 + '%');
  $('#ramOut').textContent = settings.ramGb + ' GB';
  $$('#afterLaunch button').forEach((b) => b.classList.toggle('on', b.dataset.v === settings.afterLaunch));
  $('#mcDirText').textContent = settings.mcDir;
  $('#modsDirText').textContent = settings.modsDirShown + (settings.modsDir ? '' : '  (default - made for you if it\'s missing)');
  $('#srcDirText').textContent = settings.sourceDir + '  (if this folder is missing, the launcher uses its built-in copy)';
  $('#repo').value = settings.repo || '';
  $('#jarText').textContent = settings.customJar || 'For friends: pick the Reliable Client .jar you were sent (skips building).';
  document.body.dataset.accent = settings.accent || 'purple';
  document.body.classList.toggle('owner', !!settings.owner);
  $$('#accents button').forEach((b) => b.classList.toggle('on', b.dataset.a === (settings.accent || 'purple')));
  $('#soundSwitch').classList.toggle('on', settings.sound !== false);
  $('#serverAddr').value = settings.serverAddress || '';
  $('#startUrl').value = settings.startUrl || '';
  $('#cfKey').value = settings.cfKey || '';
  $('#directSwitch').classList.toggle('on', settings.directLaunch !== false);
  $('#appId').value = settings.appId || '';
  $('#authApiKey').value = settings.authApiKey || '';
  $('#googleClientId').value = settings.googleClientId || '';
  $('#googleClientSecret').value = settings.googleClientSecret || '';
  $('#msaText').textContent = settings.signedIn ? 'Signed in as ' + (settings.msaName || '?') : (settings.appId ? 'Not signed in' : 'Paste your App ID first');
  $('#autoJoinSwitch').classList.toggle('on', settings.autoJoin !== false);
  $('#discordId').value = settings.discordId || '';
  const ps = $('#profileSelect');
  ps.innerHTML = (settings.profiles || []).map((p) => `<option ${p.name === settings.activeProfile ? 'selected' : ''}>${esc(p.name)}</option>`).join('');
  $('#friendList').innerHTML = (settings.friendCodes || []).map((f) => `
    <div class="fcode"><span class="fname">${esc(f.name)}</span><code>${esc(f.code)}</code>
    <button class="ghost small" data-fcopy="${esc(f.code)}">Copy</button><button class="ghost small" data-fdel="${esc(f.code)}">Remove</button></div>`).join('')
    || '<span class="muted" style="color:var(--dim);font-size:12px">No friend codes yet.</span>';
  $$('[data-fcopy]').forEach((b) => (b.onclick = () => { S.copy(b.dataset.fcopy); toast('Code copied - send it to your friend'); }));
  $$('[data-fdel]').forEach((b) => (b.onclick = async () => { settings = await S.removeFriendCode(b.dataset.fdel); paintSettings(); toast('Removed - now update access.json in your GitHub repo (Copy access.json)'); }));
}
async function patch(p) {
  settings = await S.setSettings(p);
  paintSettings();
  refreshStatus();
}
$('#ram').oninput = (e) => {
  e.target.style.setProperty('--fill', ((e.target.value - 2) / 14) * 100 + '%');
  $('#ramOut').textContent = e.target.value + ' GB';
};
$('#ram').onchange = (e) => patch({ ramGb: +e.target.value });
$$('#afterLaunch button').forEach((b) => (b.onclick = () => patch({ afterLaunch: b.dataset.v })));
$$('[data-open]').forEach((b) => (b.onclick = () => S.openFolder(b.dataset.open)));
$$('[data-pick]').forEach((b) => (b.onclick = async () => {
  const dir = await S.pickFolder(b.dataset.pick);
  if (dir) patch(b.dataset.pick === 'mc' ? { mcDir: dir } : b.dataset.pick === 'mods' ? { modsDir: dir } : { sourceDir: dir });
}));
$('#resetMods').onclick = () => patch({ modsDir: '' });
$('#pickJar').onclick = async () => { const f = await S.pickJar(); if (f) patch({ customJar: f }); };
$('#clearJar').onclick = () => patch({ customJar: '' });

// ------------------------------------------------------------ start
async function accessCheck() {
  if (!(await S.locked())) return;
  const lock = $('#lock');
  lock.classList.remove('hidden');
  setTimeout(() => $('#lockCode').focus(), 50);
  await new Promise((done) => {
    $('#lockForm').onsubmit = async (e) => {
      e.preventDefault();
      $('#lockErr').textContent = 'Checking...';
      if (await S.unlock($('#lockCode').value)) {
        lock.classList.add('hidden');
        done();
      } else {
        $('#lockErr').textContent = 'Wrong code - ask Slayer for it.';
        const box = $('.lockbox');
        box.classList.remove('shake'); void box.offsetWidth; box.classList.add('shake');
        $('#lockCode').select();
      }
    };
  });
}

// ------------------------------------------------------------ v0.2: player, server, ticker, logs, Modrinth, profiles, friends...
function fmtTime(ms) {
  const h = Math.floor(ms / 3600000), m = Math.floor((ms % 3600000) / 60000);
  return h ? h + 'h ' + m + 'm' : m + 'm';
}
function ago(t) {
  const d = (Date.now() - t) / 1000;
  if (d < 3600) return Math.max(1, Math.round(d / 60)) + ' min ago';
  if (d < 86400) return Math.round(d / 3600) + ' h ago';
  return Math.round(d / 86400) + ' days ago';
}

async function loadPlayer() {
  const acc = await S.account();
  const img = $('#skin');
  if (acc) {
    $('#pname').textContent = acc.name;
    img.src = 'https://mc-heads.net/body/' + (acc.uuid || acc.name) + '/108';
    img.classList.remove('none');
    img.onerror = () => img.classList.add('none');
  } else {
    img.classList.add('none');
  }
  const st = settings.stats || {};
  $('#ptime').textContent = 'Play time: ' + fmtTime(st.totalMs || 0) + (st.sessions ? ' \u00b7 ' + st.sessions + ' sessions' : '');
  $('#plast').textContent = st.lastPlayed ? 'Last played ' + ago(st.lastPlayed) : 'Not played with Reliable Client yet';
}

async function loadServerCard() {
  const addr = (settings.serverAddress || '').trim();
  const card = $('.card.srvcard');
  card.classList.toggle('hidden', !addr);
  if (!addr) return;
  $('#srvName').textContent = addr;
  const s = await S.serverStatus(addr);
  const state = $('#srvState');
  if (!s.ok) {
    state.textContent = 'can\'t check';
    state.className = '';
    return;
  }
  state.textContent = s.online ? '\u25cf online' : '\u25cf offline';
  state.className = s.online ? 'on' : 'off';
  $('#srvMotd').textContent = s.online ? (s.players.online + ' / ' + s.players.max + ' players' + (s.motd ? ' \u00b7 ' + s.motd : '')) : 'Offline - press Start';
  $('#srvJoin').classList.toggle('hidden', !s.online);
  $('#srvStart').classList.toggle('hidden', s.online || !!startWait);
  if (s.online && startWait) serverCameOnline();
  if (s.icon) $('#srvIcon').src = s.icon;
  $('#srvPlayers').innerHTML = s.online && s.players.list.length
    ? s.players.list.map((n) => `<span><img src="https://mc-heads.net/avatar/${esc(n)}/16" alt="">${esc(n)}</span>`).join('')
    : (s.online ? '<span class="muted">Nobody online right now</span>' : '');
}
$('#srvJoin').onclick = () => doPlay((settings.serverAddress || '').trim());

// Start Server: Aternos has no official way for apps to start a server, so this opens your Aternos page
// (you press Start there) and then checks every 8 seconds until the server is online.
let startWait = null;
function startUrl() {
  const u = (settings.startUrl || '').trim();
  return /^https:\/\//.test(u) ? u : 'https://aternos.org/server/';
}
$('#srvStart').onclick = () => {
  S.link(startUrl());
  $('#srvStart').classList.add('hidden');
  $('#srvWait').classList.remove('hidden');
  const started = Date.now();
  clearInterval(startWait);
  startWait = setInterval(() => {
    const secs = Math.round((Date.now() - started) / 1000);
    $('#srvWaitText').textContent = 'Press Start on Aternos - waiting for the server... ' + Math.floor(secs / 60) + ':' + String(secs % 60).padStart(2, '0');
    if (secs > 15 * 60) { stopWaiting(); toast('The server didn\'t come online in 15 minutes', true); return; }
    if (secs % 8 === 0) loadServerCard();
  }, 1000);
};
function stopWaiting() {
  clearInterval(startWait);
  startWait = null;
  $('#srvWait').classList.add('hidden');
}
$('#srvCancel').onclick = () => { stopWaiting(); loadServerCard(); };
function serverCameOnline() {
  stopWaiting();
  S.notify('Your server is online', (settings.serverAddress || 'The server') + ' is up' + (settings.autoJoin !== false ? ' - joining now' : ''));
  launchFx();
  if (settings.autoJoin !== false) doPlay((settings.serverAddress || '').trim());
  else toast('Your server is online - press Join');
}

let tickerItems = [], tickerIdx = 0;
function startTicker() {
  const first = news[0];
  tickerItems = first ? first.lines.filter((l) => l.startsWith('+')).map((l) => l.replace(/^[+*\-]\s*/, '')) : [];
  if (!tickerItems.length) { $('#ticker').classList.add('hidden'); return; }
  const t = $('#tickerText');
  t.textContent = tickerItems[0];
  setInterval(() => {
    t.classList.add('out');
    setTimeout(() => {
      tickerIdx = (tickerIdx + 1) % tickerItems.length;
      t.textContent = tickerItems[tickerIdx];
      t.classList.remove('out');
    }, 350);
  }, 5000);
}
$('#ticker').onclick = () => go('news');

async function loadLogs() {
  const l = await S.logs();
  $('#crashBadge').classList.remove('on');
  $('#crashName').textContent = l.crash ? l.crash.name + ' \u00b7 ' + ago(l.crash.time) : 'none';
  $('#crashText').textContent = l.crash ? l.crash.text : 'No crashes - nice.';
  $('#logText').textContent = l.latest || 'No game log yet - play once.';
  $('#logText').scrollTop = 1e9;
}
$('#copyCrash').onclick = async () => {
  const l = await S.logs();
  if (!l.crash) return toast('No crash report to copy');
  S.copy('Reliable Client crashed. Crash report (' + l.crash.name + '):\n\n' + l.crash.text.slice(0, 20000));
  toast('Copied - paste it in the chat with Claude');
};
$('#copyLog').onclick = () => { S.copy($('#logText').textContent); toast('Log copied'); };
$('#refreshLogs').onclick = loadLogs;

$('#repairBtn').onclick = async () => {
  $('#repairBtn').disabled = true;
  setProgress(5, 'Repairing...');
  const r = await S.repair();
  $('#repairBtn').disabled = false;
  if (r.ok) { setProgress(100, 'Repaired - Fabric, Fabric API and Reliable Client are freshly installed', 'good'); toast('Repaired'); }
  else { setProgress(0, r.error, 'err'); toast(r.error, true); }
  refreshStatus();
};

// Browse: Modrinth + CurseForge together (like Lunar's mod browser)
const TYPE_NAMES = { mod: 'mods', datapack: 'datapacks', resourcepack: 'resource packs', shader: 'shaders' };
let bType = 'mod', bSource = 'both', bQuery = '', bState = null;
async function mrLoad(reset) {
  const box = $('#mrList');
  if (reset) {
    bState = { offsetMr: 0, offsetCf: 0 };
    box.innerHTML = '<div class="empty">Searching...</div>';
  }
  const world = bType === 'datapack' ? $('#worldSel').value : '';
  if (bType === 'datapack' && !world) { box.innerHTML = '<div class="empty">No worlds yet - make a world in singleplayer first, then pick it here.</div>'; return; }
  const r = await S.browse({ source: bSource, type: bType, query: bQuery, offsetMr: bState.offsetMr, offsetCf: bState.offsetCf });
  if (reset) box.innerHTML = '';
  $('#cfNote').classList.toggle('hidden', r.warn !== 'NO_KEY');
  if (r.warn && r.warn !== 'NO_KEY') toast(r.warn, true);
  bState = { offsetMr: r.offsetMr, offsetCf: r.offsetCf };
  const have = await S.installedNames(bType, world);
  if (!r.items.length && reset) box.innerHTML = `<div class="empty">No ${TYPE_NAMES[bType]} found for 26.3.</div>`;
  box.insertAdjacentHTML('beforeend', r.items.map((h) => {
    const has = have.some((n) => n.includes((h.slug || '').toLowerCase()));
    const badge = (x) => x.source === 'modrinth' ? '<span class="src mr">Modrinth</span>' : '<span class="src cf">CurseForge</span>';
    const data = esc(JSON.stringify({ source: h.source, id: h.id, type: bType, pageUrl: h.url }));
    return `<div class="mrcard">${h.icon ? `<img src="${esc(h.icon)}" alt="">` : '<div class="noicon"></div>'}
      <div class="meta"><b>${esc(h.title)}</b><div class="srcs">${badge(h)}${h.also ? badge(h.also) : ''}</div><p>${esc(h.desc || '')}</p>
      <small>by ${esc(h.author || '?')} \u00b7 ${((h.downloads || 0) / 1e6).toFixed(1)}M downloads</small></div>
      <button class="primary small ${has ? 'done' : ''}" data-item="${data}">${has ? 'Installed' : 'Install'}</button></div>`;
  }).join(''));
  $('#mrMore').classList.toggle('hidden', !(r.moreMr || r.moreCf));
  $$('[data-item]').forEach((b) => (b.onclick = async () => {
    const item = JSON.parse(b.dataset.item);
    item.world = $('#worldSel').value;
    b.textContent = '...';
    const res = await S.browseInstall(item);
    if (res.ok && res.blocked) {
      b.textContent = 'Install';
      toast('This author only allows downloads on CurseForge - opening the page', true);
      if (res.page) S.link(res.page);
    } else if (res.ok) {
      b.textContent = 'Installed';
      b.classList.add('done');
      toast('Installed ' + res.file + (res.deps ? ' - it needs ' + res.deps + ' other mod(s) too' : ''));
    } else {
      b.textContent = 'Install';
      toast(res.error, true);
    }
  }));
}
async function loadWorlds() {
  const ws = await S.worlds();
  const sel = $('#worldSel');
  const keep = sel.value;
  sel.innerHTML = ws.map((w) => `<option>${esc(w)}</option>`).join('');
  if (ws.includes(keep)) sel.value = keep;
}
$$('#types button').forEach((b) => (b.onclick = async () => {
  $$('#types button').forEach((x) => x.classList.toggle('on', x === b));
  bType = b.dataset.t;
  $('#worldSel').classList.toggle('hidden', bType !== 'datapack');
  if (bType === 'datapack') await loadWorlds();
  mrLoad(true);
}));
$$('#sources button').forEach((b) => (b.onclick = () => {
  $$('#sources button').forEach((x) => x.classList.toggle('on', x === b));
  bSource = b.dataset.s;
  mrLoad(true);
}));
$('#worldSel').onchange = () => mrLoad(true);
$$('#modTabs button').forEach((b) => (b.onclick = () => {
  $$('#modTabs button').forEach((x) => x.classList.toggle('on', x === b));
  $('#tab-installed').classList.toggle('hidden', b.dataset.tab !== 'installed');
  $('#tab-browse').classList.toggle('hidden', b.dataset.tab !== 'browse');
  if (b.dataset.tab === 'browse' && !$('#mrList').children.length) mrLoad(true);
  if (b.dataset.tab === 'installed') loadMods();
}));
$('#mrSearch').onclick = () => { bQuery = $('#mrQuery').value.trim(); mrLoad(true); };
$('#mrQuery').onkeydown = (e) => { if (e.key === 'Enter') $('#mrSearch').onclick(); };
$('#mrMore').onclick = () => mrLoad(false);

// profiles
$('#profileSelect').onchange = async (e) => { settings = await S.switchProfile(e.target.value); paintSettings(); loadServers(); refreshStatus(); toast('Profile: ' + e.target.value); };
$('#addProfile').onclick = async () => {
  const n = $('#newProfile').value.trim();
  if (!n) return toast('Type a name for the new profile', true);
  settings = await S.addProfile(n);
  $('#newProfile').value = '';
  paintSettings();
  toast('Made profile ' + n);
};
$('#delProfile').onclick = async () => {
  if ((settings.profiles || []).length <= 1) return toast('You need at least one profile', true);
  settings = await S.removeProfile(settings.activeProfile);
  paintSettings();
};

// look, server, discord, sharing
$$('#accents button').forEach((b) => (b.onclick = () => patch({ accent: b.dataset.a })));
$('#soundSwitch').onclick = () => patch({ sound: settings.sound === false });
$('#serverAddr').onchange = async (e) => { await patch({ serverAddress: e.target.value.trim() }); loadServerCard(); };
$('#startUrl').onchange = (e) => patch({ startUrl: e.target.value.trim() });
$('#directSwitch').onclick = () => patch({ directLaunch: settings.directLaunch === false });
$('#appId').onchange = (e) => patch({ appId: e.target.value.trim() });
$('#authApiKey').onchange = (e) => patch({ authApiKey: e.target.value.trim() }).then(paintAccount);
$('#googleClientId').onchange = (e) => patch({ googleClientId: e.target.value.trim() }).then(paintAccount);
$('#googleClientSecret').onchange = (e) => patch({ googleClientSecret: e.target.value.trim() }).then(paintAccount);

// ------------------------------------------------------------ Reliable Client account (email or Google)
let rcState = { configured: false, google: false, user: null };
let acctMode = 'signin';

async function paintAccount() {
  rcState = await S.rc.state();
  const u = rcState.user;
  const chip = $('#acctChip');
  chip.classList.toggle('hidden', !rcState.configured);
  chip.classList.toggle('warn', !!u && !u.verified);
  $('#acctName').textContent = u ? u.name || u.email : 'Sign in';
  const role = u ? (u.role || 'player') : '';
  const rt = $('#acctRole');
  rt.textContent = role === 'developer' ? 'DEV' : role === 'tester' ? 'TESTER' : role ? 'PLAYER' : '';
  rt.className = 'acctrole ' + role;
  rt.style.display = role ? '' : 'none';
  const av = $('#acctAv');
  av.style.backgroundImage = u && u.photo ? `url("${u.photo.replace(/"/g, '')}")` : '';
  av.textContent = u && !u.photo ? (u.name || u.email || '?')[0].toUpperCase() : '';
  $('#rcText').textContent = !rcState.configured ? 'Accounts aren\'t switched on in this build yet'
    : u ? `Signed in as ${u.email}${u.provider === 'google' ? ' (Google)' : ''} · Role: ${({ player: 'Player', tester: 'Tester', developer: 'Developer' })[u.role || 'player']}${u.verified ? '' : ' - email not confirmed yet, check your inbox'}` : 'Not signed in';
  $('#rcOpen').style.display = u ? 'none' : '';
  $('#rcOpen').disabled = !rcState.configured;
  $('#rcOut').style.display = u ? '' : 'none';
  $('#rcVerify').style.display = u && !u.verified ? '' : 'none';
  $('#rcDel').disabled = !u;
  $('#gBtn').classList.toggle('off', !rcState.google);
  $('#gBtn').title = rcState.google ? '' : 'Google sign-in needs a Google OAuth client ID in Settings';
  return rcState;
}

function acctSetMode(m) {
  acctMode = m;
  const box = $('.acctbox');
  box.classList.toggle('signup', m === 'signup');
  $('#acctTitle').textContent = m === 'signup' ? 'Create your account' : 'Sign in';
  $('#acctGo').textContent = m === 'signup' ? 'Create account' : 'Sign in';
  $('#acctPass').autocomplete = m === 'signup' ? 'new-password' : 'current-password';
  $('#acctSwap').innerHTML = m === 'signup' ? 'Have an account? <b>Sign in</b>' : 'New here? <b>Create an account</b>';
  $('#acctForgot').style.visibility = m === 'signup' ? 'hidden' : '';
  acctMsg('');
}
const acctMsg = (t, ok) => { const e = $('#acctErr'); e.textContent = t; e.classList.toggle('ok', !!ok); };

let acctDone = null;
function openAccount(mode) {
  acctSetMode(mode || 'signin');
  $('#acct').classList.remove('hidden');
  setTimeout(() => $('#acctEmail').focus(), 50);
  return new Promise((r) => { acctDone = r; });
}
function closeAccount() {
  $('#acct').classList.add('hidden');
  S.rc.cancelGoogle();
  paintAccount();
  if (acctDone) { acctDone(); acctDone = null; }
}
async function acctResult(r, okText) {
  if (!r.ok) {
    acctMsg(r.error || 'Something went wrong');
    const box = $('.acctbox');
    box.classList.remove('shake'); void box.offsetWidth; box.classList.add('shake');
    return;
  }
  acctMsg(okText || 'Signed in', true);
  await paintAccount();
  setTimeout(closeAccount, 600);
}
$('#acctSwap').onclick = () => acctSetMode(acctMode === 'signup' ? 'signin' : 'signup');
$('#acctForm').onsubmit = async (e) => {
  e.preventDefault();
  const email = $('#acctEmail').value, pass = $('#acctPass').value;
  acctMsg(acctMode === 'signup' ? 'Creating your account...' : 'Signing in...', true);
  if (acctMode === 'signup') acctResult(await S.rc.signUp(email, pass, $('#acctNameIn').value), 'Account made - we sent you an email to confirm it');
  else acctResult(await S.rc.signIn(email, pass));
};
$('#gBtn').onclick = async () => {
  acctMsg('Finish signing in with Google in your browser...', true);
  acctResult(await S.rc.google(), 'Signed in with Google');
};
$('#acctForgot').onclick = async () => {
  const r = await S.rc.reset($('#acctEmail').value);
  r.ok ? acctMsg('Sent - check your email for a reset link', true) : acctMsg(r.error);
};
$('#acctSkip').onclick = () => { S.rc.skip(); closeAccount(); };
const DISCORD = 'https://discord.gg/uncAGfTA';
$('#discordBtn').onclick = () => S.link(DISCORD);
$('#discordTop').onclick = () => S.link(DISCORD);
$('#acctChip').onclick = () => (rcState.user ? (go('settings'), $('#rcText').scrollIntoView({ block: 'center', behavior: 'smooth' })) : openAccount());
$('#rcOpen').onclick = () => openAccount();
$('#rcOut').onclick = async () => { await S.rc.signOut(); paintAccount(); };
$('#rcVerify').onclick = async () => {
  const r = await S.rc.verify();
  $('#rcText').textContent = r.ok ? 'Confirmation email sent - click the link, then come back' : r.error;
  if (r.ok) setTimeout(async () => { await S.rc.recheck(); paintAccount(); }, 30000);
};
$('#rcDel').onclick = async () => {
  if (!confirm('Delete your Reliable Client account for good?')) return;
  const r = await S.rc.remove();
  if (!r.ok) $('#rcText').textContent = r.error + (/sign in again|recent/i.test(r.error) ? '' : '');
  paintAccount();
};

let msaUrl = '';
async function msaSignIn() {
  const r = await S.msaStart();
  if (!r.ok) return toast(r.error, true);
  msaUrl = r.url;
  $('#msaUrl').textContent = r.url.replace(/^https?:\/\//, '');
  $('#msaCode').textContent = r.code;
  $('#msaErr').innerHTML = '<span class="spin"></span> Waiting for you to sign in...';
  $('#msaBox').classList.remove('hidden');
  S.copy(r.code);
}
$('#msaIn').onclick = msaSignIn;
$('#msaOpen').onclick = () => { S.copy($('#msaCode').textContent); S.link(msaUrl); };
$('#msaCancel').onclick = () => { S.msaCancel(); $('#msaBox').classList.add('hidden'); };
$('#msaOut').onclick = async () => { settings = await S.msaSignOut(); paintSettings(); loadPlayer(); toast('Signed out'); };
S.on('msa', async (d) => {
  if (d.ok) {
    $('#msaBox').classList.add('hidden');
    settings = await S.getSettings();
    paintSettings();
    loadPlayer();
    toast('Signed in as ' + d.name + ' - Play now starts Minecraft directly');
  } else {
    $('#msaErr').textContent = d.error;
  }
});
S.on('signin', () => { toast('Sign in with Microsoft again', true); go('settings'); });
$('#cfKey').onchange = (e) => { patch({ cfKey: e.target.value.trim() }); toast('CurseForge key saved'); };
$('#autoJoinSwitch').onclick = () => patch({ autoJoin: settings.autoJoin === false });
$('#discordId').onchange = (e) => patch({ discordId: e.target.value.trim().replace(/\D/g, '') });
$('#shareLink').onclick = () => {
  const repo = (settings.repo || '').replace(/^https?:\/\/github\.com\//i, '');
  S.copy('https://github.com/' + repo + '/releases/latest');
  toast('Download link copied - send it to your friends (they also need a code)');
};
$('#newFriend').onclick = async () => {
  const n = $('#friendName').value.trim() || 'Friend';
  settings = await S.newFriendCode(n);
  $('#friendName').value = '';
  paintSettings();
  const f = settings.friendCodes[settings.friendCodes.length - 1];
  S.copy(f.code);
  toast('Code for ' + f.name + ': ' + f.code + ' (copied). Update access.json on GitHub so it works.');
};
$('#copyAccess').onclick = async () => { S.copy(await S.friendsJson()); toast('access.json copied - put it in your GitHub repo'); };

// Play animation + sound
function launchFx() {
  const fx = $('#launchFx');
  fx.classList.remove('go'); void fx.offsetWidth; fx.classList.add('go');
  if (settings.sound === false) return;
  try {
    const ac = new AudioContext();
    [523, 659, 784, 1047].forEach((f, i) => {
      const o = ac.createOscillator(), g = ac.createGain();
      o.type = 'triangle';
      o.frequency.value = f;
      const t = ac.currentTime + i * 0.09;
      g.gain.setValueAtTime(0.0001, t);
      g.gain.exponentialRampToValueAtTime(0.18, t + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t + 0.45);
      o.connect(g).connect(ac.destination);
      o.start(t);
      o.stop(t + 0.5);
    });
  } catch { /* no sound */ }
}

// background update check every 30 minutes, with a Windows notification
let notifiedFor = '';
async function backgroundCheck() {
  const u = await checkUpdates(true);
  if (!u || !u.ok || !(u.launcher || u.mod)) return;
  const key = (u.launcher ? u.launcher.version : '') + '|' + (u.mod ? u.mod.version : '');
  if (key === notifiedFor) return;
  notifiedFor = key;
  S.notify('Reliable Client update', [u.launcher && 'Launcher ' + u.launcher.version, u.mod && 'Reliable Client ' + u.mod.version].filter(Boolean).join(' + ') + ' is out - open the launcher and press Update');
}

// the Reliable Client mod on/off (Public: off until you turn it on)
function paintModCard() {
  const on = settings.modEnabled !== false;
  $('#modSwitch').classList.toggle('on', on);
  $('#modTag').textContent = on ? 'ON' : 'OFF';
  $('#modTag').classList.toggle('offtag', !on);
}
$('#modSwitch').onclick = async () => {
  const on = settings.modEnabled === false;
  const r = await S.setMod(on);
  if (!r.ok) return toast(r.error, true);
  settings = await S.getSettings();
  paintModCard();
  refreshStatus();
  toast(on ? 'Reliable Client mod is ON - it loads next time you play' : 'Reliable Client mod is OFF - Minecraft starts with just Fabric');
};

(async function init() {
  const info0 = await S.info();
  document.body.dataset.edition = info0.edition;
  document.title = info0.product;
  if (info0.edition !== 'dev') $('#lock').remove();
  else await accessCheck();
  const info = info0;
  settings = await S.getSettings();
  paintSettings();
  paintModCard();
  const rs = await paintAccount();
  if (rs.configured && !rs.user && !rs.skipped) await openAccount();
  $('#about').textContent = `${info.product} ${info.version} · Minecraft ${info.mc} · You sign in with your Microsoft account in the Minecraft Launcher - this launcher never sees your password.`;
  await Promise.all([loadNews(), loadServers()]);
  const st = await refreshStatus();
  if (st.gameRunning) setProgress(100, 'Minecraft is running', 'good');
  backgroundCheck();
  setInterval(backgroundCheck, 30 * 60 * 1000);
  startTicker();
  loadPlayer();
  loadServerCard();
  setInterval(loadServerCard, 60 * 1000);
})();
