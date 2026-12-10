const { app, BrowserWindow, ipcMain, shell, dialog, nativeImage, clipboard, Notification, safeStorage } = require('electron');
const path = require('path');
const fs = require('fs');
const core = require('./launcher-core');
const extra = require('./launcher-extra');
const direct = require('./launcher-direct');
const auth = require('./launcher-auth');

let win;
let settings;
let busy = false;

// ---- access code: the launcher only opens for people who know a code (you + friends)
// Your code is built in (only its fingerprint, SHA-256). Friend codes live in access.json in the GitHub repo,
// so you can add or turn off a friend's code without making a new launcher. Change yours in access-code.txt and rebuild.
const CODE_HASH = 'bd18ce98f5bfc2fe76a479ccc98eaa0e25acea6765c496b95b533f8809e8b596';
// Two editions from the same code: Dev (needs an access code) and Public (for everyone, no code).
let EDITION = 'public';
try { EDITION = JSON.parse(fs.readFileSync(path.join(__dirname, 'app', 'edition.json'), 'utf8')).edition === 'dev' ? 'dev' : 'public'; } catch { /* public */ }
const IS_DEV = EDITION === 'dev';
const PRODUCT = IS_DEV ? 'Reliable Dev Client' : 'Reliable Client';
const unlocked = () => !IS_DEV || (settings && !!settings.unlockedHash);
const isOwner = () => IS_DEV && settings && settings.unlockedHash === CODE_HASH;

function iconDataUrl() {
  try {
    const img = nativeImage.createFromPath(path.join(__dirname, 'assets', 'icon-256.png')).resize({ width: 128, height: 128 });
    return img.toDataURL();
  } catch {
    return null;
  }
}

function createWindow() {
  win = new BrowserWindow({
    width: 1180,
    height: 720,
    minWidth: 980,
    minHeight: 620,
    frame: false,
    backgroundColor: '#07050b',
    icon: path.join(__dirname, 'assets', 'icon.ico'),
    title: PRODUCT,
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  win.setMenuBarVisibility(false);
  win.loadFile(path.join(__dirname, 'app', 'index.html'));
  win.once('ready-to-show', () => win.show());
  // links open in the normal browser, never inside the launcher
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https:\/\//.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
}

const send = (ch, data) => win && !win.isDestroyed() && win.webContents.send(ch, data);

function readNews() {
  try {
    return JSON.parse(fs.readFileSync(path.join(__dirname, 'app', 'news.json'), 'utf8'));
  } catch {
    return [];
  }
}

function save() {
  core.saveSettings(app, settings);
}

// ---------------------------------------------------------------- profiles
// Each profile remembers its own RAM, mods folder and server. The top-level settings are the active profile.
const PROFILE_FIELDS = ['ramGb', 'modsDir', 'lastJoin'];

function ensureProfiles() {
  if (!Array.isArray(settings.profiles) || !settings.profiles.length) {
    settings.profiles = [{ name: 'Main', ramGb: settings.ramGb, modsDir: settings.modsDir || '', lastJoin: settings.lastJoin || '' }];
    settings.activeProfile = 'Main';
  }
  if (!settings.profiles.some((p) => p.name === settings.activeProfile)) settings.activeProfile = settings.profiles[0].name;
}

function storeActiveProfile() {
  const p = settings.profiles.find((x) => x.name === settings.activeProfile);
  if (p) for (const f of PROFILE_FIELDS) p[f] = settings[f];
}

function switchProfile(name) {
  storeActiveProfile();
  const p = settings.profiles.find((x) => x.name === name);
  if (!p) return;
  settings.activeProfile = name;
  for (const f of PROFILE_FIELDS) settings[f] = p[f] !== undefined ? p[f] : settings[f];
  core.ensureModsDir(settings);
}

// ---------------------------------------------------------------- game watching: play time, crashes, Discord

let gameStart = 0;
let watching = false;

async function discordActivity(playing) {
  if (!settings.discordId) return;
  if (!playing) {
    await extra.discordSet(settings.discordId, null).catch(() => {});
    return;
  }
  await extra.discordSet(settings.discordId, {
    details: 'Playing Reliable Client',
    state: settings.lastJoin ? 'on ' + settings.lastJoin : 'Minecraft ' + core.MC_VERSION,
    timestamps: { start: gameStart },
    assets: { large_image: 'logo', large_text: 'Reliable Client' },
    instance: false,
  }).catch(() => {});
}

/** After you press Play: wait for the game, count play time, notice crashes, show it on Discord. */
async function watchForGame() {
  if (watching) return;
  watching = true;
  try {
    let started = false;
    for (let i = 0; i < 300 && !started; i++) {
      if (await core.gameRunning()) started = true;
      else await new Promise((r) => setTimeout(r, 2000));
    }
    if (!started) return;
    gameStart = Date.now();
    send('game', { running: true });
    discordActivity(true);
    if (settings.afterLaunch === 'close') {
      app.quit();
      return;
    }
    if (settings.afterLaunch === 'minimize' && win) win.minimize();
    while (await core.gameRunning()) await new Promise((r) => setTimeout(r, 5000));
    // game closed
    const played = Date.now() - gameStart;
    settings.stats = settings.stats || { totalMs: 0, sessions: 0 };
    settings.stats.totalMs += played;
    settings.stats.sessions += 1;
    settings.stats.lastPlayed = Date.now();
    save();
    discordActivity(false);
    const crash = extra.crashSince(settings.mcDir, gameStart);
    send('game', { running: false, played, crash });
    if (crash && win) {
      if (win.isMinimized()) win.restore();
      win.focus();
    }
  } finally {
    watching = false;
  }
}

// ---------------------------------------------------------------- direct launch account (Microsoft sign-in)
let account = null;     // { name, uuid, accessToken, refreshToken, xuid, expires } - only in memory
let signInCancelled = false;

function saveRefresh(token) {
  try {
    settings.msa = safeStorage.isEncryptionAvailable() ? 'enc:' + safeStorage.encryptString(token).toString('base64') : '';
  } catch {
    settings.msa = '';
  }
  save();
}

function loadRefresh() {
  try {
    if (settings.msa && settings.msa.startsWith('enc:')) return safeStorage.decryptString(Buffer.from(settings.msa.slice(4), 'base64'));
  } catch { /* can't read it on this PC */ }
  return null;
}

// ---------------------------------------------------------------- Reliable Client account (email or Google, via Firebase Auth)
let rc = null;          // signed-in Reliable account, tokens only in memory (refresh token saved encrypted)
let googleCancelled = false;

function authCfg() {
  let file = {};
  try { file = JSON.parse(fs.readFileSync(path.join(__dirname, 'app', 'auth-config.json'), 'utf8')); } catch { /* none bundled */ }
  return {
    apiKey: settings.authApiKey || file.apiKey || '',
    googleClientId: settings.googleClientId || file.googleClientId || '',
    googleClientSecret: settings.googleClientSecret || file.googleClientSecret || '',
  };
}

function enc(s) {
  try { return safeStorage.isEncryptionAvailable() ? 'enc:' + safeStorage.encryptString(s).toString('base64') : ''; } catch { return ''; }
}
function dec(s) {
  try { if (s && s.startsWith('enc:')) return safeStorage.decryptString(Buffer.from(s.slice(4), 'base64')); } catch { /* other PC */ }
  return null;
}

function rcPublic(u) {
  return u ? { email: u.email, name: u.name, photo: u.photo, verified: u.verified, provider: u.provider, role: u.role || 'player' } : null;
}

async function withRole(u) {
  try { u.role = await auth.getRole(authCfg(), u); } catch { u.role = (settings.rcUser && settings.rcUser.role) || 'player'; }
  return u;
}

function rcKeep(u) {
  rc = u;
  settings.rcToken = enc(u.refreshToken);
  settings.rcProvider = u.provider;
  settings.rcUser = rcPublic(u);
  save();
  return { ok: true, user: rcPublic(u) };
}

async function rcFresh() {
  if (rc && rc.expires > Date.now()) return rc;
  const t = dec(settings.rcToken);
  if (!t) return null;
  rc = await withRole(await auth.refresh(authCfg(), t, settings.rcProvider));
  settings.rcUser = rcPublic(rc);
  if (rc.refreshToken && rc.refreshToken !== t) settings.rcToken = enc(rc.refreshToken);
  save();
  return rc;
}

const directReady = () => !!(settings.directLaunch !== false && settings.appId && settings.msa);

async function freshAccount() {
  if (account && account.expires > Date.now()) return account;
  const rt = loadRefresh();
  if (!rt) throw new Error('SIGN_IN_AGAIN');
  account = await direct.refresh(settings.appId, rt);
  saveRefresh(account.refreshToken);
  settings.msaName = account.name;
  settings.msaUuid = account.uuid;
  save();
  return account;
}

// ---------------------------------------------------------------- start

// Dev keeps the settings (and unlocked code) from when it was called "Slayer-Client Launcher"; Public has its own
app.setPath('userData', path.join(app.getPath('appData'), IS_DEV ? 'Slayer-Client Launcher' : 'Reliable Client'));
app.setAppUserModelId(IS_DEV ? 'dev.slayer.launcher' : 'dev.reliable.client');

app.whenReady().then(async () => {
  settings = core.loadSettings(app);
  core.setEdition(EDITION);
  // Public: the Reliable Client mod is off until you switch it on yourself. Dev: on.
  if (settings.modEnabled === undefined) settings.modEnabled = IS_DEV;
  settings.accent = settings.accent || 'purple';
  if (!settings.repo || /notslayerdemon999/i.test(settings.repo)) settings.repo = 'SlayerDoesThings/Slayer-Client'; // the repo moved
  settings.serverAddress = settings.serverAddress === undefined ? 'SlayPotatos.aternos.me' : settings.serverAddress;
  // old "999 only" unlock is still valid
  if (settings.unlockedHash && settings.unlockedHash !== CODE_HASH) {
    // a friend code: check it's still on the list (if we can't reach GitHub, keep it working)
    extra.friendList(settings.repo || 'SlayerDoesThings/Slayer-Client').then((list) => {
      if (list && !list.some((c) => c.hash === settings.unlockedHash)) {
        settings.unlockedHash = '';
        save();
        send('locked', true);
      }
    });
  }
  ensureProfiles();
  core.ensureModsDir(settings);
  core.setDirs(
    app.isPackaged ? path.join(process.resourcesPath, 'installer') : path.join(__dirname, '..'),
    path.join(app.getPath('userData'), 'installer'),
    path.join(app.getPath('userData'), 'downloads'));

  const shown = () => ({ ...settings, modsDirShown: core.modsDir(settings), owner: isOwner(), unlockedHash: undefined, msa: undefined, rcToken: undefined, googleClientSecret: settings.googleClientSecret ? '********' : '', signedIn: !!settings.msa });

  ipcMain.handle('win:min', () => win.minimize());
  ipcMain.handle('win:max', () => (win.isMaximized() ? win.unmaximize() : win.maximize()));
  ipcMain.handle('win:close', () => win.close());

  ipcMain.handle('info', () => ({ version: app.getVersion(), mc: core.MC_VERSION, platform: process.platform, edition: EDITION, product: PRODUCT }));
  ipcMain.handle('mod:set', async (_e, on) => {
    settings.modEnabled = !!on;
    save();
    try {
      await core.applyModToggle(settings);
      return { ok: true };
    } catch {
      return { ok: false, error: 'Close Minecraft first - the mod file is in use' };
    }
  });
  ipcMain.handle('settings:get', () => shown());
  ipcMain.handle('settings:set', (_e, patch) => {
    delete patch.unlockedHash;
    delete patch.rcToken;
    delete patch.rcUser;
    if (patch.googleClientSecret === '********') delete patch.googleClientSecret;
    settings = { ...settings, ...patch };
    settings.ramGb = Math.max(2, Math.min(16, Number(settings.ramGb) || 4));
    storeActiveProfile();
    save();
    core.ensureModsDir(settings); // new mods folder? make it
    return shown();
  });

  // access codes
  ipcMain.handle('locked', () => !unlocked());
  ipcMain.handle('unlock', async (_e, code) => {
    await new Promise((r) => setTimeout(r, 600)); // slows down guessing
    const h = extra.codeHash(code);
    let ok = h === CODE_HASH;
    if (!ok) {
      const list = await extra.friendList(settings.repo || 'SlayerDoesThings/Slayer-Client');
      ok = !!(list && list.some((c) => c.hash === h));
    }
    if (!ok) return false;
    settings.unlockedHash = h;
    save();
    return true;
  });
  ipcMain.handle('friends:new', (_e, name) => {
    if (!isOwner()) return null;
    const code = extra.newFriendCode();
    settings.friendCodes = settings.friendCodes || [];
    settings.friendCodes.push({ name: String(name || 'Friend').slice(0, 24), code, hash: extra.codeHash(code), made: Date.now() });
    save();
    return shown();
  });
  ipcMain.handle('friends:remove', (_e, code) => {
    if (!isOwner()) return null;
    settings.friendCodes = (settings.friendCodes || []).filter((f) => f.code !== code);
    save();
    return shown();
  });
  ipcMain.handle('friends:json', () => {
    if (!isOwner()) return '';
    return JSON.stringify({ codes: (settings.friendCodes || []).map((f) => ({ name: f.name, hash: f.hash })) }, null, 2);
  });

  // profiles
  ipcMain.handle('profile:switch', (_e, name) => {
    switchProfile(name);
    save();
    return shown();
  });
  ipcMain.handle('profile:add', (_e, name) => {
    name = String(name || '').trim().slice(0, 24);
    if (!name || settings.profiles.some((p) => p.name === name)) return shown();
    storeActiveProfile();
    settings.profiles.push({ name, ramGb: settings.ramGb, modsDir: settings.modsDir || '', lastJoin: '' });
    switchProfile(name);
    save();
    return shown();
  });
  ipcMain.handle('profile:remove', (_e, name) => {
    if (settings.profiles.length <= 1) return shown();
    settings.profiles = settings.profiles.filter((p) => p.name !== name);
    if (settings.activeProfile === name) switchProfile(settings.profiles[0].name);
    save();
    return shown();
  });

  ipcMain.handle('status', () => core.status(settings));
  ipcMain.handle('news', () => readNews());
  ipcMain.handle('servers', () => core.readServers(settings));
  ipcMain.handle('mods', () => core.listMods(settings));
  ipcMain.handle('mods:toggle', async (_e, file) => { await core.toggleMod(settings, file); return core.listMods(settings); });
  ipcMain.handle('open:mods', () => shell.openPath(core.ensureModsDir(settings)));
  ipcMain.handle('open:folder', (_e, which) => shell.openPath(which === 'mc' ? settings.mcDir : which === 'mods' ? core.ensureModsDir(settings)
    : which === 'crash' ? path.join(settings.mcDir, 'crash-reports') : which === 'logs' ? path.join(settings.mcDir, 'logs') : settings.sourceDir));

  ipcMain.handle('pick:folder', async (_e, which) => {
    const start = which === 'mc' ? settings.mcDir : which === 'mods' ? core.modsDir(settings) : settings.sourceDir;
    const r = await dialog.showOpenDialog(win, { properties: ['openDirectory', 'createDirectory'], defaultPath: start });
    return r.canceled ? null : r.filePaths[0];
  });
  ipcMain.handle('pick:jar', async () => {
    const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Reliable Client', extensions: ['jar'] }] });
    return r.canceled ? null : r.filePaths[0];
  });

  ipcMain.handle('play', async (_e, server) => {
    if (!unlocked()) return { ok: false, error: 'Enter the access code first.' };
    if (busy) return { ok: false, error: 'Already working...' };
    busy = true;
    try {
      settings.quickJoin = server || '';
      settings.lastJoin = server || '';
      storeActiveProfile();
      save();
      const progress = (step, pct, text) => send('progress', { step, pct, text });
      if (directReady()) {
        // like Lunar: install everything, then start Minecraft ourselves (no Minecraft Launcher)
        try {
          settings.quickJoin = ''; // the game joins by itself (--quickPlayMultiplayer)
          const prep = await core.play(settings, progress, iconDataUrl(), (line) => send('log', line), { launch: false });
          progress('auth', 1, 'Signing in to Microsoft...');
          const acc = await freshAccount();
          await direct.launch({
            mcDir: settings.mcDir, userDir: app.getPath('userData'), versionId: prep.versionId, account: acc, appId: settings.appId,
            ramGb: settings.ramGb, extraJvm: await core.modsJvmArgs(settings), join: server || '', launcherVersion: app.getVersion(),
            progress: (pct, text) => progress('direct', pct, text),
          });
          watchForGame();
          return { ok: true, direct: true };
        } catch (e) {
          if (e.message === 'APP_NOT_APPROVED') {
            send('progress', { step: 'auth', pct: 0, text: 'Your App ID isn\'t approved by Mojang yet - using the Minecraft Launcher for now' });
          } else if (e.message === 'SIGN_IN_AGAIN') {
            settings.msa = '';
            save();
            send('signin', { needed: true });
            return { ok: false, error: 'Sign in with Microsoft again (Settings - Direct launch)' };
          } else {
            return { ok: false, error: e.message };
          }
        }
      }
      await core.play(settings, (step, pct, text) => send('progress', { step, pct, text }), iconDataUrl(), (line) => send('log', line));
      watchForGame();
      return { ok: true };
    } catch (e) {
      return { ok: false, error: e.message };
    } finally {
      settings.quickJoin = '';
      busy = false;
    }
  });

  ipcMain.handle('build', async () => {
    if (!unlocked()) return { ok: false, error: 'Enter the access code first.' };
    if (busy) return { ok: false, error: 'Already working...' };
    busy = true;
    try {
      const ver = await core.build(settings, (line) => send('log', line));
      return { ok: true, version: ver };
    } catch (e) {
      return { ok: false, error: e.message };
    } finally {
      busy = false;
    }
  });

  // repair: wipe Fabric + Slayer Client + Fabric API, then install them fresh (without opening Minecraft)
  ipcMain.handle('repair', async () => {
    if (!unlocked()) return { ok: false, error: 'Enter the access code first.' };
    if (busy) return { ok: false, error: 'Already working...' };
    if (await core.gameRunning()) return { ok: false, error: 'Close Minecraft first.' };
    busy = true;
    try {
      send('progress', { step: 'repair', pct: 5, text: 'Removing the old files...' });
      const removed = await extra.repair(settings.mcDir, core.modsDir(settings), null);
      await core.play(settings, (step, pct, text) => send('progress', { step, pct, text }), iconDataUrl(), (line) => send('log', line), { launch: false });
      return { ok: true, removed };
    } catch (e) {
      return { ok: false, error: e.message };
    } finally {
      busy = false;
    }
  });

  // ---- updates (GitHub Releases)
  let lastCheck = null;
  ipcMain.handle('update:check', async () => {
    try {
      lastCheck = await core.checkUpdates(settings, app.getVersion());
      return { ok: true, ...lastCheck };
    } catch (e) {
      return { ok: false, error: e.message };
    }
  });
  ipcMain.handle('update:mod', async () => {
    if (!unlocked()) return { ok: false, error: 'Enter the access code first.' };
    if (busy) return { ok: false, error: 'Already working...' };
    busy = true;
    try {
      const u = lastCheck || (await core.checkUpdates(settings, app.getVersion()));
      if (!u.mod) return { ok: true, version: null };
      await core.downloadMod(u.mod, (p) => send('progress', { step: 'update', pct: Math.round(p * 90), text: 'Downloading Reliable Client ' + u.mod.version + '... ' + Math.round(p * 100) + '%' }));
      const v = await core.installNewestMod(settings);
      lastCheck = null;
      return { ok: true, version: v };
    } catch (e) {
      return { ok: false, error: e.message };
    } finally {
      busy = false;
    }
  });
  ipcMain.handle('update:launcher', async () => {
    if (!unlocked()) return { ok: false, error: 'Enter the access code first.' };
    if (busy) return { ok: false, error: 'Already working...' };
    busy = true;
    try {
      const u = lastCheck || (await core.checkUpdates(settings, app.getVersion()));
      if (!u.launcher) return { ok: true, version: null };
      const file = await core.downloadLauncher(u.launcher, (p) => send('progress', { step: 'update', pct: Math.round(p * 100), text: 'Downloading launcher ' + u.launcher.version + '... ' + Math.round(p * 100) + '%' }));
      send('progress', { step: 'update', pct: 100, text: 'Installing the new launcher - it reopens by itself' });
      core.runLauncherSetup(file);
      setTimeout(() => app.quit(), 800);
      return { ok: true, version: u.launcher.version };
    } catch (e) {
      return { ok: false, error: e.message };
    } finally {
      busy = false;
    }
  });

  // ---- Reliable Client account
  ipcMain.handle('rc:state', async () => {
    const cfg = authCfg();
    const st = { configured: !!cfg.apiKey, google: !!cfg.googleClientId, skipped: !!settings.rcSkipped, user: null };
    if (!cfg.apiKey) return st;
    try {
      st.user = rcPublic(await rcFresh());
    } catch (e) {
      if (/sign in again/i.test(e.message)) { settings.rcToken = ''; settings.rcUser = null; save(); }
      else st.user = settings.rcUser || null;    // offline: keep the last known account
    }
    return st;
  });
  const rcTry = (fn) => async (...a) => {
    const cfg = authCfg();
    if (!cfg.apiKey) return { ok: false, error: 'Accounts aren\'t set up yet - add the Firebase API key in Settings' };
    try { return await fn(cfg, ...a); } catch (e) { return { ok: false, error: e.message }; }
  };
  const okEmail = (e) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(String(e || '').trim());
  ipcMain.handle('rc:signup', rcTry(async (cfg, email, password, name) => {
    if (!okEmail(email)) return { ok: false, error: 'That email doesn\'t look right' };
    if (String(password || '').length < 6) return { ok: false, error: 'Password needs at least 6 characters' };
    return rcKeep(await withRole(await auth.signUp(cfg, email.trim(), password, String(name || '').trim().slice(0, 32))));
  }));
  ipcMain.handle('rc:signin', rcTry(async (cfg, email, password) => rcKeep(await withRole(await auth.signIn(cfg, String(email || '').trim(), password || '')))));
  ipcMain.handle('rc:google', rcTry(async (cfg) => {
    googleCancelled = false;
    const u = await auth.googleSignIn(cfg, (url) => shell.openExternal(url), () => googleCancelled);
    if (win) { if (win.isMinimized()) win.restore(); win.focus(); }
    return rcKeep(await withRole(u));
  }));
  ipcMain.handle('rc:google:cancel', () => { googleCancelled = true; });
  ipcMain.handle('rc:reset', rcTry(async (cfg, email) => {
    if (!okEmail(email)) return { ok: false, error: 'Type your email first' };
    await auth.resetPassword(cfg, email.trim());
    return { ok: true };
  }));
  ipcMain.handle('rc:verify', rcTry(async (cfg) => {
    const u = await rcFresh();
    if (!u) return { ok: false, error: 'Not signed in' };
    await auth.sendVerify(cfg, u.idToken);
    return { ok: true };
  }));
  ipcMain.handle('rc:recheck', rcTry(async () => {
    if (rc) rc.expires = 0;      // force a fresh look-up of "verified"
    const u = await rcFresh();
    return { ok: !!u, user: rcPublic(u) };
  }));
  ipcMain.handle('rc:skip', () => { settings.rcSkipped = true; save(); });
  ipcMain.handle('rc:signout', () => {
    rc = null;
    settings.rcToken = '';
    settings.rcUser = null;
    settings.rcSkipped = false;
    save();
    return { ok: true };
  });
  ipcMain.handle('rc:delete', rcTry(async (cfg) => {
    const u = await rcFresh();
    if (!u) return { ok: false, error: 'Not signed in' };
    await auth.deleteAccount(cfg, u.idToken);
    rc = null; settings.rcToken = ''; settings.rcUser = null; save();
    return { ok: true };
  }));

  // ---- extras
  ipcMain.handle('account', () => (settings.msaName ? { name: settings.msaName, uuid: settings.msaUuid || '' } : extra.account(settings.mcDir)));

  // Microsoft sign-in for direct launch: shows a code, you type it on microsoft.com/link
  ipcMain.handle('msa:start', async () => {
    if (!settings.appId) return { ok: false, error: 'Paste your Microsoft App ID first' };
    try {
      const st = await direct.startSignIn(settings.appId);
      signInCancelled = false;
      direct.finishSignIn(settings.appId, st, () => signInCancelled).then((acc) => {
        account = acc;
        saveRefresh(acc.refreshToken);
        settings.msaName = acc.name;
        settings.msaUuid = acc.uuid;
        save();
        send('msa', { ok: true, name: acc.name });
      }).catch((e) => send('msa', { ok: false, error: e.message === 'APP_NOT_APPROVED'
        ? 'Signed in to Microsoft, but Mojang hasn\'t approved your App ID for Minecraft yet' : e.message }));
      return { ok: true, code: st.userCode, url: st.url };
    } catch (e) {
      return { ok: false, error: e.message };
    }
  });
  ipcMain.handle('msa:cancel', () => { signInCancelled = true; });
  ipcMain.handle('msa:signout', () => {
    account = null;
    settings.msa = '';
    settings.msaName = '';
    settings.msaUuid = '';
    save();
    return shown();
  });
  ipcMain.handle('server:status', (_e, addr) => extra.serverStatus(addr || settings.serverAddress));
  ipcMain.handle('modrinth:search', (_e, q, offset) => extra.modrinthSearch(q, offset, core.MC_VERSION).catch((e) => ({ error: e.message })));
  ipcMain.handle('modrinth:install', async (_e, id) => {
    try {
      return { ok: true, ...(await extra.modrinthInstall(id, core.ensureModsDir(settings), core.MC_VERSION)) };
    } catch (e) {
      return { ok: false, error: e.message };
    }
  });
  ipcMain.handle('browse', (_e, q) => extra.browse({ ...q, cfKey: settings.cfKey || '' }, core.MC_VERSION).catch((e) => ({ items: [], warn: e.message })));
  ipcMain.handle('browse:install', async (_e, item) => {
    try {
      return { ok: true, ...(await extra.install({ ...item, cfKey: settings.cfKey || '' }, settings.mcDir, core.ensureModsDir(settings), core.MC_VERSION)) };
    } catch (e) {
      return { ok: false, error: e.message };
    }
  });
  ipcMain.handle('worlds', () => extra.worlds(settings.mcDir));
  ipcMain.handle('installed:names', (_e, type, world) => extra.installedNames(type, settings.mcDir, core.modsDir(settings), world));
  ipcMain.handle('logs', () => extra.logs(settings.mcDir));
  ipcMain.handle('copy', (_e, text) => clipboard.writeText(String(text || '')));
  ipcMain.handle('notify', (_e, title, body) => {
    if (Notification.isSupported()) new Notification({ title: title.replace('Slayer Client', PRODUCT), body, icon: path.join(__dirname, 'assets', 'icon-256.png') }).show();
  });
  ipcMain.handle('game:running', () => core.gameRunning());

  ipcMain.handle('link', (_e, url) => /^https:\/\//.test(url) && shell.openExternal(url));

  createWindow();
});

app.on('window-all-closed', () => {
  extra.discordClose();
  app.quit();
});
