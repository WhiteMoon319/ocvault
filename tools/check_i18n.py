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

LM = os.path.join(ROOT, 'java/com/whitemoon319/ocvault/ui/text/LiteraryMap.kt')
if os.path.exists(LM):
    t = open(LM, encoding='utf-8').read()
    print('LiteraryMap entries:', len(re.findall(r'R\.string\.', t)))

    # ── 漏登记检查（和 build.gradle.kts 里 verifyI18n 的同一条判据）──
    #
    # 代码里 `tr(R.string.x)` 取了 x、x 又有 _lit 版本，就必须在 LiteraryMap
    # 里登记 `x to x_lit`；漏了的话雅言模式下这句永远是白话。
    #
    # 这一段原来没有：脚本只数了 map 里有几条，不看登记了哪些 key。
    # 结果是本地一片绿、CI 挂掉（art_ai_bulk 漏登记那次就是这么来的）。
    pairs = set(re.findall(
        r'R\.string\.([A-Za-z0-9_]+)\s+to\s+R\.string\.([A-Za-z0-9_]+)', t))
    registered = {a for a, b in pairs}
    unfiled = sorted(k for k in refs if (k + '_lit') in zh and k not in registered)
    print('LiteraryMap 漏登记:', unfiled or 'none')

litkept = len([k for k in zh if k.endswith('_lit')])
print('zh _lit keys:', litkept)
bare = {k[:-4] for k in zh if k.endswith('_lit')}
unused = sorted(set(zh) - set(refs) - bare)
print('unused keys:', len(unused))
for k in unused[:40]:
    print('    ', k)
