// Slayer Client Launcher - the extras: your account & skin, server status, Modrinth mod browser,
// crash/log viewer, repair, play time, Discord status and friend codes.
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const net = require('net');
const crypto = require('crypto');

const UA = { 'User-Agent': 'Slayer-Client-Launcher/0.2 (github.com/SlayerDoesThings/Slayer-Client)' };

async function getJson(url, timeoutMs = 10000) {
  const ctl = new AbortController();
  const t = setTimeout(() => ctl.abort(), timeoutMs);
  try {
    const r = await fetch(url, { headers: UA, signal: ctl.signal });
    if (!r.ok) throw new Error(url + ' answered ' + r.status);
    return await r.json();
  } finally {
    clearTimeout(t);
  }
}

// ---------------------------------------------------------------- account (from the Minecraft Launcher's files)

function account(mcDir) {
  for (const f of ['launcher_accounts.json', 'launcher_accounts_microsoft_store.json']) {
    try {
      const j = JSON.parse(fs.readFileSync(path.join(mcDir, f), 'utf8'));
      const accs = j.accounts || {};
      const a = accs[j.activeAccountLocalId] || Object.values(accs)[0];
      const prof = a && a.minecraftProfile;
      if (prof && prof.name) return { name: prof.name, uuid: (prof.id || '').replace(/-/g, '') };
    } catch { /* try the next file */ }
  }
  return null;
}

// ---------------------------------------------------------------- server status (mcsrvstat.us)

async function serverStatus(address) {
  if (!address) return { ok: false, error: 'no address' };
  try {
    const j = await getJson('https://api.mcsrvstat.us/3/' + encodeURIComponent(address.trim()));
    return {
      ok: true,
      online: !!j.online,
      players: j.players ? { online: j.players.online || 0, max: j.players.max || 0, list: (j.players.list || []).map((p) => p.name || p) } : { online: 0, max: 0, list: [] },
      motd: j.motd && j.motd.clean ? j.motd.clean.join(' ').trim() : '',
      version: j.version || '',
      icon: j.icon || null,
    };
  } catch (e) {
    return { ok: false, error: e.message };
  }
}

// ---------------------------------------------------------------- Modrinth mod browser

async function modrinthSearch(query, offset, mcVersion) {
  const facets = JSON.stringify([['categories:fabric'], ['versions:' + mcVersion], ['project_type:mod']]);
  const url = `https://api.modrinth.com/v2/search?limit=20&offset=${offset || 0}&index=${query ? 'relevance' : 'downloads'}`
    + `&query=${encodeURIComponent(query || '')}&facets=${encodeURIComponent(facets)}`;
  const j = await getJson(url);
  return {
    total: j.total_hits,
    hits: j.hits.map((h) => ({ id: h.project_id, slug: h.slug, title: h.title, desc: h.description, icon: h.icon_url, downloads: h.downloads, author: h.author })),
  };
}

async function modrinthInstall(projectId, modsDir, mcVersion) {
  const url = `https://api.modrinth.com/v2/project/${encodeURIComponent(projectId)}/version?loaders=${encodeURIComponent('["fabric"]')}&game_versions=${encodeURIComponent(JSON.stringify([mcVersion]))}`;
  const versions = await getJson(url);
  if (!versions.length) throw new Error('No version of this mod for Minecraft ' + mcVersion + ' yet');
  const v = versions[0];
  const file = v.files.find((f) => f.primary) || v.files[0];
  const r = await fetch(file.url, { headers: UA });
  if (!r.ok) throw new Error('Download failed (' + r.status + ')');
  await fsp.mkdir(modsDir, { recursive: true });
  await fsp.writeFile(path.join(modsDir, file.filename), Buffer.from(await r.arrayBuffer()));
  const deps = (v.dependencies || []).filter((d) => d.dependency_type === 'required' && d.project_id && d.project_id !== 'P7dR8mSH'); // Fabric API is already there
  return { file: file.filename, version: v.version_number, deps: deps.map((d) => d.project_id) };
}

// ---------------------------------------------------------------- one browser for Modrinth + CurseForge (like Lunar's)
// Types: mod, datapack, resourcepack, shader. Source: modrinth, curseforge, both (mixed by popularity).

const CF_CLASS = { mod: 6, resourcepack: 12, shader: 6552, datapack: 6945 };
const MR_LOADERS = { mod: ['fabric'], datapack: ['datapack'], shader: ['iris', 'optifine'], resourcepack: ['minecraft'] };

async function cfGet(url, key) {
  const r = await fetch('https://api.curseforge.com' + url, { headers: { ...UA, 'x-api-key': key, Accept: 'application/json' } });
  if (r.status === 403 || r.status === 401) throw new Error('CurseForge said no to the API key - check it in Settings');
  if (!r.ok) throw new Error('CurseForge answered ' + r.status);
  return r.json();
}

async function mrBrowse(type, query, offset, mcVersion) {
  const facets = [['project_type:' + type], ['versions:' + mcVersion]];
  if (type === 'mod') facets.push(['categories:fabric']);
  const url = `https://api.modrinth.com/v2/search?limit=20&offset=${offset || 0}&index=${query ? 'relevance' : 'downloads'}`
    + `&query=${encodeURIComponent(query || '')}&facets=${encodeURIComponent(JSON.stringify(facets))}`;
  const j = await getJson(url);
  return {
    total: j.total_hits,
    items: j.hits.map((h) => ({ source: 'modrinth', id: h.project_id, slug: h.slug, title: h.title, desc: h.description, icon: h.icon_url,
      downloads: h.downloads, author: h.author, url: `https://modrinth.com/${type}/${h.slug}` })),
  };
}

async function cfBrowse(type, query, offset, mcVersion, key) {
  if (!key) throw new Error('NO_KEY');
  let url = `/v1/mods/search?gameId=432&classId=${CF_CLASS[type]}&gameVersion=${encodeURIComponent(mcVersion)}&pageSize=20&index=${offset || 0}`
    + `&sortField=${query ? 1 : 2}&sortOrder=desc&searchFilter=${encodeURIComponent(query || '')}`;
  if (type === 'mod') url += '&modLoaderType=4'; // Fabric
  const j = await cfGet(url, key);
  return {
    total: j.pagination ? j.pagination.totalCount : j.data.length,
    items: j.data.map((m) => ({ source: 'curseforge', id: m.id, slug: m.slug, title: m.name, desc: m.summary, icon: m.logo && m.logo.thumbnailUrl,
      downloads: m.downloadCount, author: m.authors && m.authors[0] ? m.authors[0].name : '', url: m.links && m.links.websiteUrl })),
  };
}

const norm = (t) => String(t || '').toLowerCase().replace(/[^a-z0-9]/g, '');

async function browse({ source, type, query, offsetMr, offsetCf, cfKey }, mcVersion) {
  const out = { items: [], moreMr: false, moreCf: false, offsetMr: offsetMr || 0, offsetCf: offsetCf || 0, warn: null };
  const wantMr = source !== 'curseforge', wantCf = source !== 'modrinth';
  const [mr, cf] = await Promise.all([
    wantMr ? mrBrowse(type, query, offsetMr, mcVersion).catch((e) => ({ error: e.message })) : null,
    wantCf ? cfBrowse(type, query, offsetCf, mcVersion, cfKey).catch((e) => ({ error: e.message })) : null,
  ]);
  if (mr && mr.error) out.warn = 'Modrinth: ' + mr.error;
  if (cf && cf.error) out.warn = cf.error === 'NO_KEY' ? 'NO_KEY' : 'CurseForge: ' + cf.error;
  const a = mr && mr.items ? mr.items : [], b = cf && cf.items ? cf.items : [];
  if (mr && mr.items) { out.offsetMr += a.length; out.moreMr = out.offsetMr < mr.total; }
  if (cf && cf.items) { out.offsetCf += b.length; out.moreCf = out.offsetCf < cf.total; }
  // both: mix them, the same project on both sites shows once (with both badges)
  const seen = new Map();
  for (const it of [...a, ...b]) {
    const k = norm(it.title);
    if (seen.has(k)) { seen.get(k).also = it; continue; }
    seen.set(k, it);
    out.items.push(it);
  }
  if (source === 'both' && !query) out.items.sort((x, y) => (y.downloads || 0) - (x.downloads || 0));
  return out;
}

/** Where each kind of thing goes. Datapacks go into a world's datapacks folder. */
function targetDir(type, mcDir, modsDir, world) {
  if (type === 'mod') return modsDir;
  if (type === 'resourcepack') return path.join(mcDir, 'resourcepacks');
  if (type === 'shader') return path.join(mcDir, 'shaderpacks');
  if (type === 'datapack') {
    if (!world) throw new Error('Pick a world for the datapack first');
    return path.join(mcDir, 'saves', world, 'datapacks');
  }
  throw new Error('unknown type');
}

async function saveFile(url, dir, name) {
  const r = await fetch(url, { headers: UA });
  if (!r.ok) throw new Error('Download failed (' + r.status + ')');
  await fsp.mkdir(dir, { recursive: true });
  await fsp.writeFile(path.join(dir, name), Buffer.from(await r.arrayBuffer()));
}

async function install({ source, id, type, world, cfKey, pageUrl }, mcDir, modsDir, mcVersion) {
  const dir = targetDir(type, mcDir, modsDir, world);
  if (source === 'modrinth') {
    const loaders = MR_LOADERS[type];
    const url = `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}/version?game_versions=${encodeURIComponent(JSON.stringify([mcVersion]))}`
      + (loaders ? `&loaders=${encodeURIComponent(JSON.stringify(loaders))}` : '');
    const versions = await getJson(url);
    if (!versions.length) throw new Error('No version for Minecraft ' + mcVersion + ' yet');
    const v = versions[0];
    const file = v.files.find((f) => f.primary) || v.files[0];
    await saveFile(file.url, dir, file.filename);
    const deps = (v.dependencies || []).filter((d) => d.dependency_type === 'required' && d.project_id && d.project_id !== 'P7dR8mSH');
    return { file: file.filename, dir, deps: deps.length };
  }
  // CurseForge
  let url = `/v1/mods/${id}/files?gameVersion=${encodeURIComponent(mcVersion)}&pageSize=5`;
  if (type === 'mod') url += '&modLoaderType=4';
  const j = await cfGet(url, cfKey);
  if (!j.data.length) throw new Error('No file for Minecraft ' + mcVersion + ' yet');
  const f = j.data[0];
  if (!f.downloadUrl) {
    // the author only allows downloads on curseforge.com
    return { blocked: true, page: pageUrl };
  }
  await saveFile(f.downloadUrl, dir, f.fileName);
  const deps = (f.dependencies || []).filter((d) => d.relationType === 3).length;
  return { file: f.fileName, dir, deps };
}

function worlds(mcDir) {
  const dir = path.join(mcDir, 'saves');
  try {
    return fs.readdirSync(dir, { withFileTypes: true }).filter((d) => d.isDirectory() && fs.existsSync(path.join(dir, d.name, 'level.dat')))
      .map((d) => ({ name: d.name, time: fs.statSync(path.join(dir, d.name, 'level.dat')).mtimeMs }))
      .sort((a, b) => b.time - a.time).map((w) => w.name);
  } catch {
    return [];
  }
}

/** Everything you already have of a type (file names), so cards can say "Installed". */
function installedNames(type, mcDir, modsDir, world) {
  try {
    const dir = targetDir(type, mcDir, modsDir, world);
    return fs.existsSync(dir) ? fs.readdirSync(dir).map((f) => f.toLowerCase()) : [];
  } catch {
    return [];
  }
}

// ---------------------------------------------------------------- logs & crashes

function newestFile(dir, filter) {
  try {
    let best = null;
    for (const f of fs.readdirSync(dir)) {
      if (filter && !filter(f)) continue;
      const st = fs.statSync(path.join(dir, f));
      if (!best || st.mtimeMs > best.mtime) best = { name: f, mtime: st.mtimeMs };
    }
    return best;
  } catch {
    return null;
  }
}

function logs(mcDir) {
  const out = { crash: null, latest: '' };
  const crashDir = path.join(mcDir, 'crash-reports');
  const c = newestFile(crashDir, (f) => f.endsWith('.txt'));
  if (c) out.crash = { name: c.name, time: c.mtime, text: fs.readFileSync(path.join(crashDir, c.name), 'utf8').slice(0, 60000) };
  try {
    const t = fs.readFileSync(path.join(mcDir, 'logs', 'latest.log'), 'utf8');
    out.latest = t.split(/\r?\n/).slice(-250).join('\n');
  } catch { /* no log yet */ }
  return out;
}

function crashSince(mcDir, sinceMs) {
  const c = newestFile(path.join(mcDir, 'crash-reports'), (f) => f.endsWith('.txt'));
  return c && c.mtime > sinceMs ? c.name : null;
}

// ---------------------------------------------------------------- repair

async function repair(mcDir, modsDir, downloadsDir) {
  const removed = [];
  const vdir = path.join(mcDir, 'versions');
  if (fs.existsSync(vdir)) {
    for (const d of fs.readdirSync(vdir)) {
      if (d.startsWith('fabric-loader-') && d.endsWith('-26.3')) {
        await fsp.rm(path.join(vdir, d), { recursive: true, force: true });
        removed.push('Fabric ' + d);
      }
    }
  }
  if (fs.existsSync(modsDir)) {
    for (const f of fs.readdirSync(modsDir)) {
      if (/^slayer[-_ ]?client.*\.jar$/i.test(f) || /^fabric-api-.*\.jar$/i.test(f)) {
        await fsp.rm(path.join(modsDir, f), { force: true });
        removed.push(f);
      }
    }
  }
  if (downloadsDir && fs.existsSync(downloadsDir)) await fsp.rm(downloadsDir, { recursive: true, force: true });
  return removed;
}

// ---------------------------------------------------------------- Discord status (Rich Presence over Discord's local pipe)

const discord = { sock: null, ready: false, clientId: null, start: null };

function discordPacket(op, obj) {
  const body = Buffer.from(JSON.stringify(obj));
  const head = Buffer.alloc(8);
  head.writeInt32LE(op, 0);
  head.writeInt32LE(body.length, 4);
  return Buffer.concat([head, body]);
}

function discordConnect(clientId) {
  return new Promise((resolve) => {
    if (discord.sock && discord.clientId === clientId && discord.ready) return resolve(true);
    discordClose();
    if (!clientId || process.platform !== 'win32') return resolve(false);
    let i = 0;
    const tryPipe = () => {
      if (i > 9) return resolve(false);
      const s = net.createConnection('\\\\?\\pipe\\discord-ipc-' + i++);
      let done = false;
      s.once('connect', () => {
        discord.sock = s;
        discord.clientId = clientId;
        s.write(discordPacket(0, { v: 1, client_id: clientId }));
      });
      s.on('data', () => {
        if (!done) {
          done = true;
          discord.ready = true;
          resolve(true);
        }
      });
      s.once('error', () => {
        if (!done) {
          done = true;
          tryPipe();
        }
      });
      s.on('close', () => {
        if (discord.sock === s) {
          discord.sock = null;
          discord.ready = false;
        }
      });
    };
    tryPipe();
  });
}

async function discordSet(clientId, activity) {
  if (!(await discordConnect(clientId))) return false;
  discord.sock.write(discordPacket(1, { cmd: 'SET_ACTIVITY', args: { pid: process.pid, activity }, nonce: crypto.randomUUID() }));
  return true;
}

function discordClose() {
  try { if (discord.sock) discord.sock.destroy(); } catch { /* already closed */ }
  discord.sock = null;
  discord.ready = false;
}

// ---------------------------------------------------------------- friend codes (list of code fingerprints kept in the GitHub repo)

const codeHash = (c) => crypto.createHash('sha256').update('slayer-client:' + String(c || '').trim().toUpperCase().replace(/\s+/g, '')).digest('hex');

async function friendList(repo) {
  // access.json in the repo: { "codes": [ { "name": "Alex", "hash": "..." } ] } - remove a line to turn a code off
  for (const branch of ['main', 'master']) {
    try {
      const j = await getJson(`https://raw.githubusercontent.com/${repo}/${branch}/access.json?t=${Date.now()}`, 8000);
      if (j && Array.isArray(j.codes)) return j.codes;
    } catch { /* try the next branch */ }
  }
  return null; // couldn't check (offline / no file yet)
}

function newFriendCode() {
  const abc = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let s = 'SC-';
  for (let i = 0; i < 6; i++) s += abc[crypto.randomInt(abc.length)];
  return s;
}

module.exports = {
  account, serverStatus, modrinthSearch, modrinthInstall, browse, install, worlds, installedNames, logs, crashSince, repair,
  discordSet, discordClose, codeHash, friendList, newFriendCode,
};
