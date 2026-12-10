// Slayer Client Launcher - everything that touches Minecraft files lives here.
// Plays through the official Minecraft Launcher (it does the Microsoft sign-in),
// but sets everything up first so Slayer-Client is installed, up to date and selected.
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const os = require('os');
const { spawn, execFile } = require('child_process');

const MC_VERSION = '26.3';
const FALLBACK_LOADER = '0.20.1';
const PROFILE_KEY = 'slayer-client';
const UA = { 'User-Agent': 'Reliable-Client-Launcher/0.4' };

// ---------------------------------------------------------------- built-in installer
// The launcher carries its own copy of the Slayer-Client installer + code (resources/installer).
// It's copied to a writable folder and built there when you don't have a Slayer-Client folder.
const dirs = { bundled: null, work: null, downloads: null };
function setDirs(bundled, work, downloads) {
  dirs.bundled = bundled;
  dirs.work = work;
  dirs.downloads = downloads;
}

async function copyDir(from, to) {
  await fsp.mkdir(to, { recursive: true });
  for (const e of await fsp.readdir(from, { withFileTypes: true })) {
    const a = path.join(from, e.name), b = path.join(to, e.name);
    if (e.isDirectory()) await copyDir(a, b);
    else await fsp.copyFile(a, b);
  }
}

/** Where to build from: your own Slayer-Client folder if you have one, otherwise the built-in copy. */
async function installerDir(s) {
  if (exists(path.join(s.sourceDir, 'install.ps1'))) return s.sourceDir;
  if (!dirs.bundled || !exists(path.join(dirs.bundled, 'install.ps1'))) {
    throw new Error('No Reliable Client installer found - reinstall the launcher or set the Reliable Client folder in Settings.');
  }
  const stampFile = path.join(dirs.work, '.bundle-stamp');
  const stamp = String(fs.statSync(path.join(dirs.bundled, 'install.ps1')).mtimeMs) + ':' + (await fsp.readFile(path.join(dirs.bundled, 'gradle.properties'), 'utf8')).length;
  const have = exists(stampFile) ? fs.readFileSync(stampFile, 'utf8') : '';
  if (have !== stamp) {
    // fresh code from this launcher version (keeps .tools = the downloaded Java / Gradle, and the version counter)
    await fsp.rm(path.join(dirs.work, 'src'), { recursive: true, force: true });
    const keepProps = exists(path.join(dirs.work, 'gradle.properties')) ? fs.readFileSync(path.join(dirs.work, 'gradle.properties'), 'utf8') : null;
    await copyDir(dirs.bundled, dirs.work);
    if (keepProps) {
      const ver = /^mod_version=(.+)$/m.exec(keepProps);
      const p = path.join(dirs.work, 'gradle.properties');
      if (ver) fs.writeFileSync(p, fs.readFileSync(p, 'utf8').replace(/^mod_version=.+$/m, 'mod_version=' + ver[1].trim()));
    }
    fs.writeFileSync(stampFile, stamp);
  }
  return dirs.work;
}

// ---------------------------------------------------------------- settings

function settingsFile(app) {
  return path.join(app.getPath('userData'), 'settings.json');
}

function defaultSettings() {
  return {
    mcDir: path.join(process.env.APPDATA || os.homedir(), '.minecraft'),
    sourceDir: path.join(os.homedir(), 'Desktop', 'Slayer-Client'),
    repo: 'SlayerDoesThings/Slayer-Client',
    customJar: '',
    ramGb: 4,
    afterLaunch: 'minimize', // minimize | close | stay
    quickJoin: '',
    accent: 'purple',
  };
}

function loadSettings(app) {
  try {
    return { ...defaultSettings(), ...JSON.parse(fs.readFileSync(settingsFile(app), 'utf8')) };
  } catch {
    return defaultSettings();
  }
}

function saveSettings(app, s) {
  fs.mkdirSync(path.dirname(settingsFile(app)), { recursive: true });
  fs.writeFileSync(settingsFile(app), JSON.stringify(s, null, 2));
}

// ---------------------------------------------------------------- helpers

const exists = (p) => fs.existsSync(p);

/** "Reliable-Client-1.43.jar" (or the old "Slayer-Client-1.36.jar", or ".jar.disabled") -> [1, 43] */
function jarVersion(name) {
  const m = /^(?:slayer|reliable)[-_ ]?client-?([\d.]+)\.jar(?:\.disabled)?$/i.exec(name);
  return m ? m[1].split('.').map((n) => parseInt(n, 10) || 0) : null;
}

// ---------------------------------------------------------------- edition (Dev = with access code, Public = for everyone)
let EDITION = 'public';
function setEdition(e) {
  EDITION = e === 'dev' ? 'dev' : 'public';
}

/** Public edition: the Reliable Client mod stays off until you switch it on. Renames the jar to .jar / .jar.disabled. */
async function applyModToggle(s) {
  const dir = modsDir(s);
  if (!exists(dir)) return;
  const on = s.modEnabled !== false;
  for (const f of fs.readdirSync(dir)) {
    if (!jarVersion(f)) continue;
    const off = /\.disabled$/i.test(f);
    if (on && off) await fsp.rename(path.join(dir, f), path.join(dir, f.replace(/\.disabled$/i, '')));
    if (!on && !off) await fsp.rename(path.join(dir, f), path.join(dir, f + '.disabled'));
  }
}

function cmpVer(a, b) {
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    const d = (a[i] || 0) - (b[i] || 0);
    if (d) return d;
  }
  return 0;
}

const verText = (v) => (v ? v.join('.') : null);

async function getJson(url) {
  const r = await fetch(url, { headers: UA });
  if (!r.ok) throw new Error(`${url} answered ${r.status}`);
  return r.json();
}

async function download(url, dest) {
  const r = await fetch(url, { headers: UA });
  if (!r.ok) throw new Error(`Download failed (${r.status}): ${url}`);
  const buf = Buffer.from(await r.arrayBuffer());
  await fsp.mkdir(path.dirname(dest), { recursive: true });
  await fsp.writeFile(dest + '.part', buf);
  await fsp.rename(dest + '.part', dest);
}

function run(cmd, args, opts = {}) {
  return new Promise((resolve) => {
    execFile(cmd, args, { windowsHide: true, ...opts }, (err, stdout) => resolve(err ? '' : String(stdout)));
  });
}

// ---------------------------------------------------------------- what's installed

function defaultModsDir(s) {
  return path.join(s.mcDir, 'mods');
}

function modsDir(s) {
  return s.modsDir && s.modsDir.trim() ? s.modsDir.trim() : defaultModsDir(s);
}

/** Makes the mods folder if you don't have one. Returns its path. */
function ensureModsDir(s) {
  const d = modsDir(s);
  try { fs.mkdirSync(d, { recursive: true }); } catch { /* bad path - shown in Settings */ }
  return d;
}

/** Windows short name (no spaces) so it fits in Java arguments. */
async function shortPath(p) {
  if (!/\s/.test(p) || process.platform !== 'win32') return p;
  const out = await run('cmd.exe', ['/d', '/c', `for %I in ("${p}") do @echo %~sI`]);
  return out.trim().split(/\r?\n/).pop() || p;
}

function installedSlayerJar(s) {
  const dir = modsDir(s);
  if (!exists(dir)) return null;
  let best = null;
  for (const f of fs.readdirSync(dir)) {
    const v = jarVersion(f);
    if (v && (!best || cmpVer(v, best.v) > 0)) best = { name: f, v };
  }
  return best;
}

/** Newest Slayer-Client jar available to install: a jar you picked, or the build folder. */
function availableSlayerJar(s) {
  const found = [];
  if (s.customJar && exists(s.customJar)) {
    found.push({ file: s.customJar, v: jarVersion(path.basename(s.customJar)) || [0] });
  }
  if (dirs.downloads && exists(dirs.downloads)) {
    for (const f of fs.readdirSync(dirs.downloads)) {
      const v = jarVersion(f);
      if (v) found.push({ file: path.join(dirs.downloads, f), v });
    }
  }
  for (const base of [s.sourceDir, dirs.work].filter(Boolean)) {
    const libs = path.join(base, 'build', 'libs');
    if (!exists(libs)) continue;
    for (const f of fs.readdirSync(libs)) {
      const v = jarVersion(f);
      if (v && !/sources/i.test(f)) found.push({ file: path.join(libs, f), v });
    }
  }
  found.sort((a, b) => cmpVer(b.v, a.v));
  return found[0] || null;
}

function fabricVersionId(s) {
  const dir = path.join(s.mcDir, 'versions');
  if (!exists(dir)) return null;
  const ids = fs.readdirSync(dir).filter((d) => d.startsWith('fabric-loader-') && d.endsWith('-' + MC_VERSION)
    && exists(path.join(dir, d, d + '.json')));
  ids.sort().reverse();
  return ids[0] || null;
}

function fabricApiJar(s) {
  const dir = modsDir(s);
  if (!exists(dir)) return null;
  return fs.readdirSync(dir).find((f) => /^fabric-api-.*\+26\.3.*\.jar$/i.test(f)) || null;
}

async function status(s) {
  const inst = installedSlayerJar(s);
  const avail = availableSlayerJar(s);
  const launcher = await findLauncher();
  return {
    mcDirOk: exists(s.mcDir),
    modsDir: ensureModsDir(s),
    mcDir: s.mcDir,
    installed: verText(inst && inst.v),
    available: verText(avail && avail.v),
    updateReady: !!(avail && (!inst || cmpVer(avail.v, inst.v) > 0)),
    fabric: fabricVersionId(s),
    fabricApi: fabricApiJar(s),
    sourceOk: exists(path.join(s.sourceDir, 'install.ps1')),
    builtIn: !!(dirs.bundled && exists(path.join(dirs.bundled, 'install.ps1'))),
    launcherFound: !!launcher,
    gameRunning: await gameRunning(),
  };
}

// ---------------------------------------------------------------- Play

/**
 * Gets everything ready, then opens the Minecraft Launcher with Slayer-Client selected.
 * progress(step, percent, text)
 */
async function play(s, progress, iconDataUrl, onLine, opts = {}) {
  if (!exists(s.mcDir)) {
    throw new Error('Minecraft isn\'t installed yet (no .minecraft folder). Install the Minecraft Launcher, sign in, and start Minecraft once.');
  }
  const mods = ensureModsDir(s);

  // 1. Fabric Loader
  progress('fabric', 10, 'Checking Fabric Loader...');
  let versionId = fabricVersionId(s);
  if (!versionId) {
    progress('fabric', 15, 'Installing Fabric Loader for ' + MC_VERSION + '...');
    let loader = FALLBACK_LOADER;
    try {
      const list = await getJson('https://meta.fabricmc.net/v2/versions/loader/' + MC_VERSION);
      const stable = list.find((l) => l.loader && l.loader.stable) || list[0];
      if (stable) loader = stable.loader.version;
    } catch { /* use fallback */ }
    const json = await getJson(`https://meta.fabricmc.net/v2/versions/loader/${MC_VERSION}/${loader}/profile/json`);
    versionId = json.id;
    const vdir = path.join(s.mcDir, 'versions', versionId);
    await fsp.mkdir(vdir, { recursive: true });
    await fsp.writeFile(path.join(vdir, versionId + '.json'), JSON.stringify(json, null, 2));
    // the launcher wants a jar next to the json (an empty one is fine, Fabric adds the real game)
    const emptyZip = Buffer.from([0x50, 0x4b, 0x05, 0x06, ...new Array(18).fill(0)]);
    await fsp.writeFile(path.join(vdir, versionId + '.jar'), emptyZip);
  }
  progress('fabric', 30, 'Fabric Loader ready (' + versionId + ')');

  // 2. Fabric API
  if (!fabricApiJar(s)) {
    progress('api', 35, 'Downloading Fabric API...');
    const url = 'https://api.modrinth.com/v2/project/fabric-api/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D';
    const versions = await getJson(url);
    if (!versions.length) throw new Error('No Fabric API found for ' + MC_VERSION);
    const file = versions[0].files.find((f) => f.primary) || versions[0].files[0];
    await download(file.url, path.join(mods, file.filename));
  }
  progress('api', 50, 'Fabric API ready');

  // 3. Slayer-Client (nothing to install yet -> build it with the built-in installer)
  progress('client', 55, 'Checking Reliable Client...');
  let inst = installedSlayerJar(s);
  let avail = availableSlayerJar(s);
  if (!inst && !avail) {
    // a friend without the code: take Slayer-Client from GitHub first, build only if it isn't there
    try {
      const u = await checkUpdates(s, '0.0.0');
      if (u.mod) {
        progress('client', 56, 'Downloading Reliable Client ' + u.mod.version + ' from GitHub...');
        await downloadMod(u.mod, (p) => progress('client', 56 + Math.round(p * 10), 'Downloading Reliable Client ' + u.mod.version + '... ' + Math.round(p * 100) + '%'));
        avail = availableSlayerJar(s);
      }
    } catch { /* offline or no release yet - build instead */ }
  }
  if (!inst && !avail) {
    progress('client', 56, 'Building Reliable Client for the first time (a few minutes)...');
    await build(s, onLine || (() => {}));
    inst = installedSlayerJar(s);
    avail = availableSlayerJar(s);
  }
  if (avail && (!inst || cmpVer(avail.v, inst.v) > 0)) {
    if (await gameRunning()) throw new Error('Close Minecraft first - it\'s using the old Reliable Client.');
    for (const f of fs.readdirSync(mods)) {
      if (jarVersion(f)) await fsp.rm(path.join(mods, f), { force: true });
    }
    await fsp.copyFile(avail.file, path.join(mods, path.basename(avail.file)));
    progress('client', 70, 'Installed Reliable Client ' + verText(avail.v));
  } else if (!inst) {
    throw new Error('Reliable Client couldn\'t be built. Look at the log in Settings, or pick a Reliable Client .jar there.');
  } else {
    progress('client', 70, 'Reliable Client ' + verText(inst.v) + ' is up to date');
  }

  // the Reliable Client mod on or off (Public edition: off until you switch it on in Mods)
  await applyModToggle(s);

  // 4. Quick join (the mod reads this at the title screen and joins the server)
  const qj = path.join(s.mcDir, 'config', 'slayer-client-quickjoin.txt');
  await fsp.mkdir(path.dirname(qj), { recursive: true });
  if (s.quickJoin) await fsp.writeFile(qj, s.quickJoin.trim());
  else await fsp.rm(qj, { force: true });
  // the in-game Start Server button uses the same page + server as the launcher
  await fsp.writeFile(path.join(s.mcDir, 'config', 'slayer-client-server.txt'),
    (s.startUrl || 'https://aternos.org/server/') + '\n' + (s.serverAddress || ''));

  // 5. Launcher profile, selected
  progress('profile', 80, 'Selecting the Reliable Client profile...');
  await writeProfile(s, versionId, iconDataUrl);

  if (opts.launch === false) {
    progress('launch', 100, 'Everything is installed and ready');
    return { versionId };
  }
  // 6. Fresh Minecraft Launcher
  progress('launch', 90, 'Opening the Minecraft Launcher...');
  await closeLauncher();
  const opened = await openLauncher();
  if (!opened) throw new Error('Couldn\'t find the Minecraft Launcher. Open it yourself and pick "Slayer-Client".');
  progress('launch', 100, 'Press PLAY in the Minecraft Launcher - Reliable Client is selected');
  return { versionId };
}

/** Extra Java arguments so Fabric also loads a mods folder outside .minecraft. */
async function modsJvmArgs(s) {
  if (path.resolve(modsDir(s)).toLowerCase() === path.resolve(defaultModsDir(s)).toLowerCase()) return [];
  return ['-Dfabric.addMods=' + path.resolve(modsDir(s))];
}

async function writeProfile(s, versionId, iconDataUrl) {
  const files = ['launcher_profiles.json', 'launcher_profiles_microsoft_store.json']
    .map((f) => path.join(s.mcDir, f))
    .filter((f, i) => i === 0 || exists(f));
  const now = new Date().toISOString();
  // a mods folder somewhere else than .minecraft\mods: tell Fabric to load it too
  let extraMods = '';
  if (path.resolve(modsDir(s)).toLowerCase() !== path.resolve(defaultModsDir(s)).toLowerCase()) {
    extraMods = `-Dfabric.addMods=${await shortPath(path.resolve(modsDir(s)))} `;
  }
  for (const file of files) {
    let data = { profiles: {}, settings: {}, version: 3 };
    try { data = JSON.parse(await fsp.readFile(file, 'utf8')); } catch { /* new file */ }
    data.profiles = data.profiles || {};
    const old = data.profiles[PROFILE_KEY] || {};
    data.profiles[PROFILE_KEY] = {
      ...old,
      name: EDITION === 'dev' ? 'Reliable Dev Client' : 'Reliable Client',
      type: 'custom',
      lastVersionId: versionId,
      icon: iconDataUrl || old.icon || 'Furnace',
      javaArgs: extraMods + `-Xmx${s.ramGb}G -Xms${Math.min(2, s.ramGb)}G -XX:+UseG1GC -XX:+UnlockExperimentalVMOptions -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M -XX:+ParallelRefProcEnabled -XX:+DisableExplicitGC`,
      created: old.created || now,
      lastUsed: now, // newest = the one the launcher has selected
    };
    await fsp.writeFile(file, JSON.stringify(data, null, 2));
  }
}

// ---------------------------------------------------------------- Minecraft Launcher

async function storeLauncherFamily() {
  if (process.platform !== 'win32') return null;
  const out = await run('powershell.exe', ['-NoProfile', '-Command',
    "(Get-AppxPackage -Name 'Microsoft.4297127D64EC6' -ErrorAction SilentlyContinue).PackageFamilyName"]);
  return out.trim() || null;
}

async function findLauncher() {
  if (process.platform !== 'win32') return null;
  const fam = await storeLauncherFamily();
  if (fam) return { store: fam };
  const pf86 = process.env['ProgramFiles(x86)'] || 'C:\\Program Files (x86)';
  const paths = [
    'C:\\XboxGames\\Minecraft Launcher\\Content\\Minecraft.exe',
    path.join(pf86, 'Minecraft Launcher', 'MinecraftLauncher.exe'),
    path.join(process.env.ProgramFiles || 'C:\\Program Files', 'Minecraft Launcher', 'MinecraftLauncher.exe'),
    path.join(process.env.LOCALAPPDATA || '', 'Programs', 'Minecraft Launcher', 'MinecraftLauncher.exe'),
  ];
  for (const d of 'DEFGH') paths.push(`${d}:\\XboxGames\\Minecraft Launcher\\Content\\Minecraft.exe`);
  const exe = paths.find(exists);
  return exe ? { exe } : null;
}

async function launcherPids() {
  if (process.platform !== 'win32') return [];
  const out = await run('powershell.exe', ['-NoProfile', '-Command',
    "Get-Process -Name 'MinecraftLauncher','Minecraft' -ErrorAction SilentlyContinue | " +
    "Where-Object { -not $_.Path -or $_.Path -match 'Minecraft Launcher|MinecraftLauncher|XboxGames' } | ForEach-Object { $_.Id }"]);
  return out.split(/\s+/).filter(Boolean);
}

async function closeLauncher() {
  let pids = await launcherPids();
  if (!pids.length) return;
  // ask nicely, then make sure (the game - javaw.exe - is never touched)
  await run('powershell.exe', ['-NoProfile', '-Command',
    `foreach ($i in @(${pids.join(',')})) { try { [void](Get-Process -Id $i).CloseMainWindow() } catch {} }`]);
  for (let i = 0; i < 10 && (await launcherPids()).length; i++) await new Promise((r) => setTimeout(r, 500));
  pids = await launcherPids();
  if (pids.length) await run('taskkill.exe', ['/F', ...pids.flatMap((p) => ['/PID', p])]);
  await new Promise((r) => setTimeout(r, 800));
}

async function openLauncher() {
  const l = await findLauncher();
  if (!l) return false;
  if (l.store) {
    spawn('explorer.exe', [`shell:AppsFolder\\${l.store}!Minecraft`], { detached: true, stdio: 'ignore' }).unref();
  } else {
    spawn(l.exe, [], { detached: true, stdio: 'ignore', cwd: path.dirname(l.exe) }).unref();
  }
  return true;
}

async function gameRunning() {
  if (process.platform !== 'win32') return false;
  const out = await run('tasklist.exe', ['/FI', 'IMAGENAME eq javaw.exe', '/FO', 'CSV', '/NH', '/V']);
  return /minecraft/i.test(out);
}

// ---------------------------------------------------------------- Build & Update (runs install.ps1)

async function build(s, onLine) {
  const dir = await installerDir(s);
  onLine('>> Building from ' + (dir === s.sourceDir ? 'your Slayer-Client folder' : 'the launcher\'s built-in installer'));
  return new Promise((resolve, reject) => {
    const script = path.join(dir, 'install.ps1');
    const p = spawn('powershell.exe', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', script, '-FromLauncher', '-ModsDir', ensureModsDir(s)],
      { cwd: dir, windowsHide: true });
    let okVer = null;
    const feed = (chunk) => String(chunk).split(/\r?\n/).forEach((line) => {
      if (!line.trim()) return;
      const m = /SLAYER_BUILD_OK\s+(\S+)/.exec(line);
      if (m) okVer = m[1];
      else onLine(line);
    });
    p.stdout.on('data', feed);
    p.stderr.on('data', feed);
    p.on('close', (code) => (code === 0 ? resolve(okVer) : reject(new Error('Build failed - see the log (build-log.txt in the Reliable Client folder).'))));
  });
}

// ---------------------------------------------------------------- updates from GitHub Releases
// A release (tag v0.2.0) can hold: Slayer-Client-Launcher-Setup.exe (new launcher) and/or Slayer-Client-1.37.jar (new mod).

function semver(t) {
  return String(t || '').replace(/^(launcher-)?v/i, '').split('.').map((n) => parseInt(n, 10) || 0);
}

async function checkUpdates(s, appVersion) {
  const repo = (s.repo || '').trim().replace(/^https?:\/\/github\.com\//i, '').replace(/\/+$/, '');
  if (!/^[\w.-]+\/[\w.-]+$/.test(repo)) throw new Error('Set the GitHub repo in Settings (like name/Slayer-Client).');
  const r = await fetch(`https://api.github.com/repos/${repo}/releases?per_page=15`, { headers: { ...UA, Accept: 'application/vnd.github+json' } });
  if (r.status === 404) throw new Error('GitHub repo ' + repo + ' not found (it has to be public).');
  if (!r.ok) throw new Error('GitHub answered ' + r.status + ' - try again in a minute.');
  const releases = (await r.json()).filter((x) => !x.draft);
  const out = { repo, url: `https://github.com/${repo}/releases`, launcher: null, mod: null, latestTag: releases[0] ? releases[0].tag_name : null };

  // newest launcher setup in any release
  // launcher releases are tagged launcher-v0.2.0 (mod releases are v1.37), so a new mod never looks like a new launcher
  for (const rel of releases) {
    const want = EDITION === 'dev' ? /^Reliable-Dev-Client-Setup.*\.exe$/i : /^Reliable-Client-Setup.*\.exe$/i;
    const a = rel.assets.find((x) => want.test(x.name));
    if (!a || !/^launcher-v/i.test(rel.tag_name)) continue;
    if (cmpVer(semver(rel.tag_name), semver(appVersion)) > 0) {
      out.launcher = { version: rel.tag_name.replace(/^(launcher-)?v/i, ''), url: a.browser_download_url, name: a.name, size: a.size, notes: rel.body || '' };
    }
    break;
  }
  // newest Slayer-Client jar in any release
  let best = null;
  for (const rel of releases) {
    for (const a of rel.assets) {
      const v = jarVersion(a.name);
      if (v && (!best || cmpVer(v, best.v) > 0)) best = { v, url: a.browser_download_url, name: a.name, size: a.size, notes: rel.body || '' };
    }
  }
  const inst = installedSlayerJar(s);
  const avail = availableSlayerJar(s);
  const have = [inst && inst.v, avail && avail.v].filter(Boolean).sort((a, b) => cmpVer(b, a))[0];
  if (best && (!have || cmpVer(best.v, have) > 0)) out.mod = { version: verText(best.v), url: best.url, name: best.name, size: best.size, notes: best.notes };
  return out;
}

async function downloadTo(url, dest, onProgress) {
  const r = await fetch(url, { headers: UA, redirect: 'follow' });
  if (!r.ok) throw new Error('Download failed (' + r.status + ')');
  const total = Number(r.headers.get('content-length')) || 0;
  await fsp.mkdir(path.dirname(dest), { recursive: true });
  const out = fs.createWriteStream(dest + '.part');
  let got = 0;
  const reader = r.body.getReader();
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    got += value.length;
    if (!out.write(Buffer.from(value))) await new Promise((res) => out.once('drain', res));
    if (total && onProgress) onProgress(got / total);
  }
  await new Promise((res, rej) => out.end((e) => (e ? rej(e) : res())));
  await fsp.rename(dest + '.part', dest);
  return dest;
}

/** Downloads a Slayer-Client jar from GitHub; Play (or installMod) puts it in the mods folder. */
async function downloadMod(mod, onProgress) {
  const dest = path.join(dirs.downloads, mod.name);
  if (!exists(dest)) await downloadTo(mod.url, dest, onProgress);
  return dest;
}

/** Puts the newest available Slayer-Client into the mods folder now. */
async function installNewestMod(s) {
  const avail = availableSlayerJar(s);
  if (!avail) return null;
  if (await gameRunning()) throw new Error('Close Minecraft first - it\'s using the old Reliable Client.');
  const mods = modsDir(s);
  await fsp.mkdir(mods, { recursive: true });
  for (const f of fs.readdirSync(mods)) if (jarVersion(f)) await fsp.rm(path.join(mods, f), { force: true });
  await fsp.copyFile(avail.file, path.join(mods, path.basename(avail.file)));
  await applyModToggle(s);
  return verText(avail.v);
}

async function downloadLauncher(l, onProgress) {
  return downloadTo(l.url, path.join(os.tmpdir(), 'Slayer-Client-Launcher-Setup-' + l.version + '.exe'), onProgress);
}

/** Runs the new setup quietly; it reopens the launcher when it's done. */
function runLauncherSetup(file) {
  spawn(file, ['/S'], { detached: true, stdio: 'ignore' }).unref();
}

// ---------------------------------------------------------------- servers.dat (uncompressed NBT)

function readServers(s) {
  const file = path.join(s.mcDir, 'servers.dat');
  if (!exists(file)) return [];
  try {
    const root = readNbt(fs.readFileSync(file));
    return (root.servers || []).map((x) => ({ name: x.name || x.ip, ip: x.ip, icon: x.icon || null }));
  } catch {
    return [];
  }
}

function readNbt(buf) {
  let i = 0;
  const u8 = () => buf.readUInt8(i++);
  const i16 = () => { const v = buf.readInt16BE(i); i += 2; return v; };
  const u16 = () => { const v = buf.readUInt16BE(i); i += 2; return v; };
  const i32 = () => { const v = buf.readInt32BE(i); i += 4; return v; };
  const str = () => { const n = u16(); const v = buf.toString('utf8', i, i + n); i += n; return v; };
  const payload = (t) => {
    switch (t) {
      case 1: return buf.readInt8(i++);
      case 2: return i16();
      case 3: return i32();
      case 4: i += 8; return 0;
      case 5: i += 4; return 0;
      case 6: i += 8; return 0;
      case 7: { const n = i32(); i += n; return null; }
      case 8: return str();
      case 9: { const et = u8(); const n = i32(); const a = []; for (let k = 0; k < n; k++) a.push(payload(et)); return a; }
      case 10: { const o = {}; for (;;) { const tt = u8(); if (tt === 0) return o; const name = str(); o[name] = payload(tt); } }
      case 11: { const n = i32(); i += n * 4; return null; }
      case 12: { const n = i32(); i += n * 8; return null; }
      default: throw new Error('bad nbt tag ' + t);
    }
  };
  const t = u8();
  str();
  return payload(t);
}

// ---------------------------------------------------------------- mods list

function listMods(s) {
  const dir = modsDir(s);
  if (!exists(dir)) return [];
  return fs.readdirSync(dir)
    .filter((f) => /\.jar(\.disabled)?$/i.test(f))
    .map((f) => {
      const st = fs.statSync(path.join(dir, f));
      return { file: f, name: f.replace(/\.disabled$/i, ''), enabled: !/\.disabled$/i.test(f), size: st.size, client: !!jarVersion(f), locked: /^fabric-api-/i.test(f) };
    })
    .sort((a, b) => Number(b.locked) - Number(a.locked) || a.name.localeCompare(b.name));
}

async function toggleMod(s, file) {
  const dir = modsDir(s);
  const from = path.join(dir, file);
  const to = /\.disabled$/i.test(file) ? from.replace(/\.disabled$/i, '') : from + '.disabled';
  await fsp.rename(from, to);
}

module.exports = {
  MC_VERSION, setDirs, setEdition, applyModToggle, loadSettings, modsJvmArgs, checkUpdates, downloadMod, installNewestMod, downloadLauncher, runLauncherSetup, saveSettings, status, play, build, readServers, listMods, toggleMod,
  gameRunning, openLauncher, closeLauncher, modsDir, ensureModsDir, defaultModsDir,
};
