// Puts the fingerprint of the code in access-code.txt into main.js (run before building).
const fs = require('fs'), path = require('path'), crypto = require('crypto');
const code = fs.readFileSync(path.join(__dirname, '..', 'access-code.txt'), 'utf8').trim().toUpperCase().replace(/\s+/g, '');
const hash = crypto.createHash('sha256').update('slayer-client:' + code).digest('hex');
const f = path.join(__dirname, '..', 'main.js');
fs.writeFileSync(f, fs.readFileSync(f, 'utf8').replace(/const CODE_HASH = '[^']*';/, `const CODE_HASH = '${hash}';`));
console.log('access code set');
