import os as _os
# 仓库根 = tools/ 的上一级。这样不论从哪个工作目录调用都能找到 app/src。
_os.chdir(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))))
import re, os, glob, collections

ROOT = 'app/src/main'
SP = os.path.join(ROOT, 'res/values/strings.xml')
EN = os.path.join(ROOT, 'res/values-en/strings.xml')


def parse(p):
    t = open(p, encoding='utf-8').read()
    d = {}
    for m in re.finditer(r'<string\s+name="([^"]+)"[^>]*>(.*?)</string>', t, re.S):
        d[m.group(1)] = m.group(2)
    return d


zh = parse(SP)
en = parse(EN) if os.path.exists(EN) else {}
print('zh keys:', len(zh), ' en keys:', len(en))

raw = open(SP, encoding='utf-8').read()
names = re.findall(r'<string\s+name="([^"]+)"', raw)
dup = [k for k, v in collections.Counter(names).items() if v > 1]
print('duplicate keys in zh:', dup or 'none')

if os.path.exists(EN):
    namesen = re.findall(r'<string\s+name="([^"]+)"', open(EN, encoding='utf-8').read())
    dupen = [k for k, v in collections.Counter(namesen).items() if v > 1]
    print('duplicate keys in en:', dupen or 'none')

print('only in zh:', sorted(set(zh) - set(en))[:30])
print('only in en:', sorted(set(en) - set(zh))[:30])

bad = []
for k in zh:
    if k in en:
        a = set(re.findall(r'%\d+\$[sd]', zh[k]))
        b = set(re.findall(r'%\d+\$[sd]', en[k]))
        if a != b:
            bad.append((k, sorted(a), sorted(b)))
print('placeholder mismatch zh/en:', bad or 'none')

badl = []
for k in zh:
    if k.endswith('_lit'):
        base = k[:-4]
        a = set(re.findall(r'%\d+\$[sd]', zh[k]))
        b = set(re.findall(r'%\d+\$[sd]', zh.get(base, '')))
        if a != b:
            badl.append((k, sorted(a), sorted(b)))
print('placeholder mismatch lit/plain:', badl or 'none')

refs = {}
for f in glob.glob(ROOT + '/**/*.kt', recursive=True):
    src = open(f, encoding='utf-8').read()
    for m in re.finditer(r'R\.string\.([A-Za-z0-9_]+)', src):
        refs.setdefault(m.group(1), set()).add(os.path.basename(f))

missing = {k: v for k, v in refs.items() if k not in zh}
print('code refs total:', len(refs))
print('MISSING keys referenced in code:', len(missing))
for k, v in sorted(missing.items()):
    print('    ', k, sorted(v))

folder = os.path.join(ROOT, 'java/com/whitemoon319/ocvault/ui/text')
registry = open(os.path.join(folder, 'LiteraryMap.kt'), encoding='utf-8').read()
tables = sorted(glob.glob(os.path.join(folder, 'Literary*Terms.kt')))
groups = [os.path.basename(path)[len('Literary'):-len('Terms.kt')] for path in tables]
calls = re.findall(r'register(\w+)Terms\(\)', registry)
pairs = []
for table in tables:
    with open(table, encoding='utf-8') as f:
        pairs.extend(re.findall(r'put\(R\.string\.(\w+),\s*R\.string\.(\w+)\)', f.read()))
counts = collections.Counter(k for k, _ in pairs)
unfiled = sorted({k[:-4] for k in zh if k.endswith('_lit')} - counts.keys())
wrong = [(k, v) for k, v in pairs if v != k + '_lit' or k not in zh or v not in zh]
repeated = sorted(k for k in counts if counts[k] > 1)
print('LiteraryMap tables:', len(tables), 'pairs:', len(pairs))
print('LiteraryMap 漏登记:', unfiled or 'none')
if sorted(groups) != sorted(calls) or unfiled or wrong or repeated:
    raise SystemExit(f'雅言映射错误：文件 {groups}, 注册 {calls}, 错配 {wrong}, 重复 {repeated}')

litkept = len([k for k in zh if k.endswith('_lit')])
print('zh _lit keys:', litkept)
bare = {k[:-4] for k in zh if k.endswith('_lit')}
unused = sorted(set(zh) - set(refs) - bare)
print('unused keys:', len(unused))
for k in unused[:40]:
    print('    ', k)
