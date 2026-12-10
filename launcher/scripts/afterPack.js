// Puts the Slayer-Client icon + name on the .exe (building on Linux can't do it the usual way).
const fs = require('fs');
const path = require('path');

exports.default = async function afterPack(ctx) {
  if (ctx.electronPlatformName !== 'win32') return;
  const ResEdit = await import('resedit');
  const PELib = await import('pe-library');
  const exeName = ctx.packager.appInfo.productFilename + '.exe';
  const exePath = path.join(ctx.appOutDir, exeName);
  const exe = PELib.NtExecutable.from(fs.readFileSync(exePath), { ignoreCert: true });
  const res = PELib.NtExecutableResource.from(exe);
  const ico = ResEdit.Data.IconFile.from(fs.readFileSync(path.join(__dirname, '..', 'assets', 'icon.ico')));
  const groups = ResEdit.Resource.IconGroupEntry.fromEntries(res.entries);
  const ids = groups.length ? groups.map((g) => g.id) : [1];
  for (const id of ids) {
    ResEdit.Resource.IconGroupEntry.replaceIconsForResource(res.entries, id, 1033, ico.icons.map((i) => i.data));
  }
  const vi = ResEdit.Resource.VersionInfo.fromEntries(res.entries)[0];
  if (vi) {
    const v = ctx.packager.appInfo.version.split('.').map(Number);
    vi.setFileVersion(v[0], v[1], v[2], 0, 1033);
    vi.setProductVersion(v[0], v[1], v[2], 0, 1033);
    vi.setStringValues({ lang: 1033, codepage: 1200 }, {
      FileDescription: ctx.packager.appInfo.productName,
      ProductName: ctx.packager.appInfo.productName,
      CompanyName: 'Slayer',
      OriginalFilename: exeName,
      InternalName: ctx.packager.appInfo.productName,
      LegalCopyright: '',
    });
    vi.outputToResourceEntries(res.entries);
  }
  res.outputResource(exe);
  fs.writeFileSync(exePath, Buffer.from(exe.generate()));
  console.log('  • icon + name set on', exeName);
};
