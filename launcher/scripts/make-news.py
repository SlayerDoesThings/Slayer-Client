# Turns the mod's UpdateLog.java into app/news.json for the launcher's news feed.
import json, re, sys, pathlib
root = pathlib.Path(__file__).resolve().parents[2]
src = (root / 'src/client/java/dev/slayer/client/gui/UpdateLog.java').read_text(encoding='utf8')
props = (root / 'gradle.properties').read_text(encoding='utf8')
cur = re.search(r'(?m)^mod_version=(.+)$', props).group(1).strip()
entries = []
for m in re.finditer(r'new Entry\((NEXT|"[^"]*"),\s*"((?:[^"\\]|\\.)*)",\s*List\.of\((.*?)\)\)', src, re.S):
    ver = m.group(1)
    lines = re.findall(r'"((?:[^"\\]|\\.)*)"', m.group(3))
    un = lambda s: json.loads('"' + s + '"')
    entries.append({
        'version': 'Next' if ver == 'NEXT' else un(ver[1:-1]),
        'title': un(m.group(2)),
        'lines': [un(l) for l in lines],
    })
out = pathlib.Path(__file__).resolve().parents[1] / 'app/news.json'
out.write_text(json.dumps(entries, ensure_ascii=False, indent=1), encoding='utf8')
print(len(entries), 'entries; current build', cur)
