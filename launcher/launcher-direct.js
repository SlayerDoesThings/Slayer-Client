// Slayer Client Launcher - direct launch (like Lunar): sign in with Microsoft, then start Minecraft (javaw.exe) ourselves.
// No Minecraft Launcher window. Needs a Microsoft "App ID" that Mojang approved for Minecraft sign-in.
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const crypto = require('crypto');
const { spawn } = require('child_process');

const UA = { 'User-Agent': 'Slayer-Client-Launcher/0.3' };
const SCOPE = 'XboxLive.signin offline_access';

// ---------------------------------------------------------------- small helpers

async function post(url, body, form) {
  const r = await fetch(url, {
    method: 'POST',
    headers: form ? { ...UA, 'Content-Type': 'application/x-www-form-urlencoded' } : { ...UA, 'Content-Type': 'application/json', Accept: 'application/json' },
    body: form ? new URLSearchParams(body).toString() : JSON.stringify(body),
  });
  const text = await r.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* not json */ }
  return { status: r.status, ok: r.ok, json, text };
}

async function getJson(url, headers) {
  const r = await fetch(url, { headers: { ...UA, ...(headers || {}) } });
  if (!r.ok) throw new Error(url.split('?')[0] + ' answered ' + r.status);
  return r.json();
}

const exists = (p) => fs.existsSync(p);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function sha1File(p) {
  return crypto.createHash('sha1').update(fs.readFileSync(p)).digest('hex');
}

/** Downloads unless the file is already there with the right size (and sha1 when we know it). */
async function fetchFile(url, dest, size, sha1) {
  if (exists(dest)) {
    const st = fs.statSync(dest);
    if ((!size || st.size === size) && (!sha1 || st.size > 5e6 || sha1File(dest) === sha1)) return false;
  }
  for (let tries = 0; ; tries++) {
    try {
      const r = await fetch(url, { headers: UA });
      if (!r.ok) throw new Error('Download failed (' + r.status + '): ' + url);
      const buf = Buffer.from(await r.arrayBuffer());
      await fsp.mkdir(path.dirname(dest), { recursive: true });
      await fsp.writeFile(dest + '.part', buf);
      await fsp.rename(dest + '.part', dest);
      return true;
    } catch (e) {
      if (tries >= 2) throw e;
      await sleep(800);
    }
  }
}

/** Runs jobs with a few at a time. */
async function pool(items, n, fn, onDone) {
  let i = 0, done = 0;
  const workers = Array.from({ length: n }, async () => {
    while (i < items.length) {
      const item = items[i++];
      await fn(item);
      done++;
      if (onDone) onDone(done, items.length);
    }
  });
  await Promise.all(workers);
}

// ---------------------------------------------------------------- Microsoft sign-in (device code: you type a code on microsoft.com/link)

/** Step 1: get a code to show. */
async function startSignIn(appId) {
  const r = await post('https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode', { client_id: appId, scope: SCOPE }, true);
  if (!r.ok) throw new Error('Microsoft didn\'t accept the App ID (' + ((r.json && r.json.error_description) || r.status) + ')');
  return { userCode: r.json.user_code, url: r.json.verification_uri, deviceCode: r.json.device_code, interval: r.json.interval || 5, expiresIn: r.json.expires_in };
}

/** Step 2: wait until you've typed the code, then turn it into a Minecraft login. */
async function finishSignIn(appId, start, isCancelled) {
  const until = Date.now() + start.expiresIn * 1000;
  while (Date.now() < until) {
    if (isCancelled && isCancelled()) throw new Error('Cancelled');
    await sleep(start.interval * 1000);
    const r = await post('https://login.microsoftonline.com/consumers/oauth2/v2.0/token', {
      grant_type: 'urn:ietf:params:oauth:grant-type:device_code', client_id: appId, device_code: start.deviceCode,
    }, true);
    if (r.ok) return minecraftLogin(r.json.access_token, r.json.refresh_token);
    const err = r.json && r.json.error;
    if (err === 'authorization_pending') continue;
    if (err === 'slow_down') { start.interval += 5; continue; }
    throw new Error('Sign-in failed: ' + ((r.json && r.json.error_description) || err || r.status));
  }
  throw new Error('The code ran out - try again');
}

/** Uses the saved refresh token to sign in again without asking. */
async function refresh(appId, refreshToken) {
  const r = await post('https://login.microsoftonline.com/consumers/oauth2/v2.0/token', {
    grant_type: 'refresh_token', client_id: appId, refresh_token: refreshToken, scope: SCOPE,
  }, true);
  if (!r.ok) throw new Error('SIGN_IN_AGAIN');
  return minecraftLogin(r.json.access_token, r.json.refresh_token || refreshToken);
}

/** Microsoft token -> Xbox Live -> XSTS -> Minecraft token + profile. */
async function minecraftLogin(msToken, refreshToken) {
  const xbl = await post('https://user.auth.xboxlive.com/user/authenticate', {
    Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: 'd=' + msToken },
    RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT',
  });
  if (!xbl.ok) throw new Error('Xbox Live sign-in failed (' + xbl.status + ')');
  const uhs = xbl.json.DisplayClaims.xui[0].uhs;
  const xsts = await post('https://xsts.auth.xboxlive.com/xsts/authorize', {
    Properties: { SandboxId: 'RETAIL', UserTokens: [xbl.json.Token] },
    RelyingParty: 'rp://api.minecraftservices.com/', TokenType: 'JWT',
  });
  if (!xsts.ok) {
    const code = xsts.json && xsts.json.XErr;
    const why = {
      2148916233: 'this Microsoft account has no Xbox profile yet - sign in once on xbox.com',
      2148916235: 'Xbox Live isn\'t available in your country',
      2148916238: 'this is a child account - an adult has to add it to a Microsoft family',
    }[code];
    throw new Error('Xbox sign-in failed' + (why ? ': ' + why : ' (' + (code || xsts.status) + ')'));
  }
  const xuid = xsts.json.DisplayClaims.xui[0].xid || '';
  const mc = await post('https://api.minecraftservices.com/authentication/login_with_xbox', { identityToken: `XBL3.0 x=${uhs};${xsts.json.Token}` });
  if (mc.status === 403) throw new Error('APP_NOT_APPROVED');
  if (!mc.ok) throw new Error('Minecraft sign-in failed (' + mc.status + ')');
  const token = mc.json.access_token;
  const prof = await fetch('https://api.minecraftservices.com/minecraft/profile', { headers: { ...UA, Authorization: 'Bearer ' + token } });
  if (prof.status === 404) throw new Error('This Microsoft account doesn\'t own Minecraft Java Edition');
  if (!prof.ok) throw new Error('Couldn\'t load your Minecraft profile (' + prof.status + ')');
  const p = await prof.json();
  return { name: p.name, uuid: p.id, accessToken: token, refreshToken, xuid, expires: Date.now() + (mc.json.expires_in || 86400) * 1000 - 60000 };
}

// ---------------------------------------------------------------- game files

const OS = 'windows';

function rulesAllow(rules, features) {
  if (!rules || !rules.length) return true;
  let ok = false;
  for (const r of rules) {
    let match = true;
    if (r.os) {
      if (r.os.name && r.os.name !== OS) match = false;
      if (r.os.arch && r.os.arch !== 'x86_64' && r.os.arch !== 'x64') match = false;
    }
    if (r.features) for (const [k, v] of Object.entries(r.features)) if (!!features[k] !== v) match = false;
    if (match) ok = r.action === 'allow';
  }
  return ok;
}

function mavenPath(name) {
  // group:artifact:version[:classifier][@ext]
  let [coords, ext] = name.split('@');
  ext = ext || 'jar';
  const [group, artifact, version, classifier] = coords.split(':');
  return group.replace(/\./g, '/') + '/' + artifact + '/' + version + '/' + artifact + '-' + version + (classifier ? '-' + classifier : '') + '.' + ext;
}

async function vanillaJson(mcDir, id) {
  const file = path.join(mcDir, 'versions', id, id + '.json');
  if (exists(file)) return JSON.parse(fs.readFileSync(file, 'utf8'));
  const manifest = await getJson('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json');
  const v = manifest.versions.find((x) => x.id === id);
  if (!v) throw new Error('Minecraft ' + id + ' not found');
  const json = await getJson(v.url);
  await fsp.mkdir(path.dirname(file), { recursive: true });
  await fsp.writeFile(file, JSON.stringify(json));
  return json;
}

/** Fabric's version file "inherits" the vanilla one - merge them into one. */
async function resolveVersion(mcDir, versionId) {
  const own = JSON.parse(fs.readFileSync(path.join(mcDir, 'versions', versionId, versionId + '.json'), 'utf8'));
  if (!own.inheritsFrom) return own;
  const base = await vanillaJson(mcDir, own.inheritsFrom);
  const libs = [];
  const seen = new Set();
  for (const l of [...(own.libraries || []), ...(base.libraries || [])]) {
    const parts = l.name.split(':');
    const key = parts[0] + ':' + parts[1] + (parts[3] ? ':' + parts[3] : '');
    if (seen.has(key)) continue; // Fabric's newer copy wins
    seen.add(key);
    libs.push(l);
  }
  return {
    ...base,
    id: own.id,
    mainClass: own.mainClass || base.mainClass,
    libraries: libs,
    arguments: {
      game: [...((base.arguments && base.arguments.game) || []), ...((own.arguments && own.arguments.game) || [])],
      jvm: [...((base.arguments && base.arguments.jvm) || []), ...((own.arguments && own.arguments.jvm) || [])],
    },
    inheritsFrom: own.inheritsFrom,
  };
}

/** Downloads everything Minecraft needs (skips what's already there). progress(pct, text) */
async function prepareGame(mcDir, version, features, progress) {
  const libDir = path.join(mcDir, 'libraries');
  const classpath = [];
  const natives = [];
  const libJobs = [];
  for (const l of version.libraries) {
    if (!rulesAllow(l.rules, features)) continue;
    let rel, url, size, sha1;
    if (l.downloads && l.downloads.artifact) {
      ({ path: rel, url, size, sha1 } = l.downloads.artifact);
    } else {
      rel = mavenPath(l.name);
      url = (l.url || 'https://libraries.minecraft.net/').replace(/\/?$/, '/') + rel;
      sha1 = l.sha1;
      size = l.size;
    }
    const dest = path.join(libDir, rel);
    libJobs.push({ url, dest, size, sha1 });
    if (/:natives-/.test(l.name)) natives.push(dest);
    classpath.push(dest);
  }
  progress(5, 'Checking game libraries...');
  await pool(libJobs, 8, (j) => fetchFile(j.url, j.dest, j.size, j.sha1), (d, n) => progress(5 + Math.round((d / n) * 20), 'Libraries ' + d + ' / ' + n));

  // the game itself
  const vid = version.inheritsFrom || version.id;
  const clientJar = path.join(mcDir, 'versions', vid, vid + '.jar');
  progress(26, 'Checking Minecraft ' + vid + '...');
  await fetchFile(version.downloads.client.url, clientJar, version.downloads.client.size, version.downloads.client.sha1);
  classpath.push(clientJar);

  // assets (sounds, languages, textures that aren't in the jar)
  const ai = version.assetIndex;
  const idxFile = path.join(mcDir, 'assets', 'indexes', ai.id + '.json');
  await fetchFile(ai.url, idxFile, ai.size, ai.sha1);
  const objects = JSON.parse(fs.readFileSync(idxFile, 'utf8')).objects;
  const assetJobs = Object.values(objects).map((o) => ({ hash: o.hash, size: o.size }));
  const missing = assetJobs.filter((o) => {
    const p = path.join(mcDir, 'assets', 'objects', o.hash.slice(0, 2), o.hash);
    return !exists(p) || fs.statSync(p).size !== o.size;
  });
  if (missing.length) {
    await pool(missing, 16, (o) => fetchFile(`https://resources.download.minecraft.net/${o.hash.slice(0, 2)}/${o.hash}`,
      path.join(mcDir, 'assets', 'objects', o.hash.slice(0, 2), o.hash), o.size, null),
    (d, n) => progress(30 + Math.round((d / n) * 40), 'Game sounds & assets ' + d + ' / ' + n));
  }

  // logging config
  let logArg = null;
  const lc = version.logging && version.logging.client;
  if (lc && lc.file) {
    const lf = path.join(mcDir, 'assets', 'log_configs', lc.file.id);
    await fetchFile(lc.file.url, lf, lc.file.size, lc.file.sha1);
    logArg = lc.argument.replace('${path}', lf);
  }

  // natives (LWJGL .dll files)
  const nativesDir = path.join(mcDir, 'versions', version.id, 'natives');
  await fsp.mkdir(nativesDir, { recursive: true });
  const AdmZip = require('adm-zip');
  for (const jar of natives) {
    try {
      const zip = new AdmZip(jar);
      for (const e of zip.getEntries()) {
        if (e.isDirectory || e.entryName.startsWith('META-INF') || !/\.(dll|so|dylib)$/i.test(e.entryName)) continue;
        const out = path.join(nativesDir, path.basename(e.entryName));
        if (!exists(out)) fs.writeFileSync(out, e.getData());
      }
    } catch { /* not a zip we can read - LWJGL extracts by itself */ }
  }
  return { classpath, nativesDir, logArg };
}

// ---------------------------------------------------------------- Java (Mojang's own runtime, like the official launcher)

async function java(mcDir, userDir, version, progress) {
  const comp = (version.javaVersion && version.javaVersion.component) || 'java-runtime-delta';
  const candidates = [
    path.join(mcDir, 'runtime', comp, 'windows-x64', comp, 'bin', 'javaw.exe'),
    path.join(process.env.LOCALAPPDATA || '', 'Packages', 'Microsoft.4297127D64EC6_8wekyb3d8bbwe', 'LocalCache', 'Local', 'runtime', comp, 'windows-x64', comp, 'bin', 'javaw.exe'),
    path.join(userDir, 'runtime', comp, 'bin', 'javaw.exe'),
  ];
  const found = candidates.find(exists);
  if (found) return found;
  progress(72, 'Downloading Java for Minecraft (first time only)...');
  const all = await getJson('https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json');
  const entry = (all['windows-x64'] || {})[comp];
  if (!entry || !entry.length) throw new Error('No Java ' + comp + ' for Windows from Mojang');
  const manifest = await getJson(entry[0].manifest.url);
  const root = path.join(userDir, 'runtime', comp);
  const files = Object.entries(manifest.files);
  for (const [rel, f] of files) if (f.type === 'directory') await fsp.mkdir(path.join(root, rel), { recursive: true });
  const jobs = files.filter(([, f]) => f.type === 'file').map(([rel, f]) => ({ rel, f }));
  await pool(jobs, 8, (j) => fetchFile(j.f.downloads.raw.url, path.join(root, j.rel), j.f.downloads.raw.size, null),
    (d, n) => progress(72 + Math.round((d / n) * 15), 'Java ' + d + ' / ' + n));
  return path.join(root, 'bin', 'javaw.exe');
}

// ---------------------------------------------------------------- launch

function fill(str, vars) {
  return str.replace(/\$\{(\w+)\}/g, (m, k) => (vars[k] !== undefined ? vars[k] : m));
}

function collectArgs(list, vars, features) {
  const out = [];
  for (const a of list || []) {
    if (typeof a === 'string') out.push(fill(a, vars));
    else if (rulesAllow(a.rules, features)) for (const v of [].concat(a.value)) out.push(fill(v, vars));
  }
  return out;
}

/**
 * Starts Minecraft directly. Returns the game process.
 * o: { mcDir, userDir, versionId, account, appId, ramGb, extraJvm, join, launcherVersion, progress }
 */
async function launch(o) {
  const features = { is_demo_user: false, has_custom_resolution: false, has_quick_plays_support: false,
    is_quick_play_singleplayer: false, is_quick_play_multiplayer: !!o.join, is_quick_play_realms: false };
  o.progress(2, 'Reading Minecraft ' + o.versionId + '...');
  const version = await resolveVersion(o.mcDir, o.versionId);
  const files = await prepareGame(o.mcDir, version, features, o.progress);
  const javaw = await java(o.mcDir, o.userDir, version, o.progress);
  const sep = ';';
  const vars = {
    natives_directory: files.nativesDir, launcher_name: 'slayer-client-launcher', launcher_version: o.launcherVersion || '0.3',
    classpath: files.classpath.join(sep), classpath_separator: sep, library_directory: path.join(o.mcDir, 'libraries'),
    version_name: version.id, game_directory: o.mcDir, assets_root: path.join(o.mcDir, 'assets'), assets_index_name: version.assetIndex.id,
    auth_player_name: o.account.name, auth_uuid: o.account.uuid, auth_access_token: o.account.accessToken, clientid: o.appId,
    auth_xuid: o.account.xuid || '', user_type: 'msa', version_type: 'Slayer Client', quickPlayMultiplayer: o.join || '',
    primary_jar_name: path.basename(files.classpath[files.classpath.length - 1]),
  };
  const jvm = [
    `-Xmx${o.ramGb}G`, `-Xms${Math.min(2, o.ramGb)}G`, '-XX:+UseG1GC', '-XX:+UnlockExperimentalVMOptions', '-XX:G1NewSizePercent=20', '-XX:G1ReservePercent=20', '-XX:MaxGCPauseMillis=50', '-XX:G1HeapRegionSize=32M', '-XX:+ParallelRefProcEnabled', '-XX:+DisableExplicitGC',
    ...(o.extraJvm || []),
    ...(files.logArg ? [files.logArg] : []),
    ...collectArgs(version.arguments.jvm, vars, features),
  ];
  const game = collectArgs(version.arguments.game, vars, features);
  o.progress(95, 'Starting Minecraft...');
  const proc = spawn(javaw, [...jvm, version.mainClass, ...game], { cwd: o.mcDir, detached: true, stdio: 'ignore', windowsHide: false });
  proc.unref();
  return proc;
}

module.exports = { startSignIn, finishSignIn, refresh, launch };
