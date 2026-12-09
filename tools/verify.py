"""推前体检：key 一致性 / 实参数 / 括号 / tr() 位置 / XML 转义。"""
import os as _os
# 仓库根 = tools/ 的上一级。这样不论从哪个工作目录调用都能找到 app/src。
_os.chdir(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))))
import glob
import os
import re

BASE = 'app/src/main/java'
SP = 'app/src/main/res/values/strings.xml'
EN = 'app/src/main/res/values-en/strings.xml'


def parse(p):
    return {m.group(1): m.group(2) for m in re.finditer(
        r'<string\s+name="([^"]+)"[^>]*>(.*?)</string>', open(p, encoding='utf-8').read(), re.S)}


zh, en = parse(SP), parse(EN)
print('key: zh=%d en=%d  zh-only=%s en-only=%s'
      % (len(zh), len(en), sorted(set(zh) - set(en)), sorted(set(en) - set(zh))))

bad = [k for k in zh if k in en and set(re.findall(r'%\d+\$[sd]', zh[k])) != set(re.findall(r'%\d+\$[sd]', en[k]))]
print('中英占位符不一致:', bad or 'none')
bad = [k for k in zh if k.endswith('_lit')
       and set(re.findall(r'%\d+\$[sd]', zh[k])) != set(re.findall(r'%\d+\$[sd]', zh.get(k[:-4], '')))]
print('雅言/白话占位符不一致:', bad or 'none')

files = sorted(glob.glob(BASE + '/**/*.kt', recursive=True))
refs = set()
for f in files:
    for m in re.finditer(r'R\.string\.([A-Za-z0-9_]+)', open(f, encoding='utf-8').read()):
        refs.add(m.group(1))
print('代码引用:', len(refs), ' 缺失:', sorted(refs - set(zh)) or 'none')


def args_of(src, i):
    """数 `tr(...)` 的实参个数。

    两个坑都在这里踩过：

    · 嵌套调用里的逗号不算 —— 靠 depth 区分；
    · **尾随逗号不算一个参数**。Kotlin 风格普遍是

          tr(
              R.string.x,
              other(...),
          )

      最后一个逗号后面只有空白就结束，按「见到逗号就 +1」会数出 4 个参数。
    """
    depth, args = 0, 0
    last_comma = -1
    while i < len(src):
        c = src[i]
        if c in '([{':
            depth += 1
        elif c in ')]}':
            if depth == 0:
                if last_comma >= 0 and src[last_comma + 1:i].strip() == '':
                    args -= 1
                return args
            depth -= 1
        elif c == ',' and depth == 0:
            args += 1
            last_comma = i
        i += 1
    return args


bad = 0
for f in files:
    src = open(f, encoding='utf-8').read()
    for m in re.finditer(r'tr\(\s*R\.string\.([A-Za-z0-9_]+)', src):
        idx = [int(x) for x in re.findall(r'%(\d+)\$[sd]', zh.get(m.group(1), ''))]
        need = max(idx) if idx else 0
        if need != args_of(src, m.end()):
            print('  传参不符 %s:%d %s 传%d 要%d' % (os.path.basename(f),
                                                src.count('\n', 0, m.start()) + 1, m.group(1),
                                                args_of(src, m.end()), need))
            bad += 1
print('传参不符:', bad)


def strip(src):
    out = []
    i, n = 0, len(src)
    while i < n:
        if src.startswith('//', i):
            j = src.find('\n', i)
            i = n if j < 0 else j
            continue
        if src.startswith('/*', i):
            j = src.find('*/', i + 2)
            i = n if j < 0 else j + 2
            continue
        c = src[i]
        if c in '"\'':
            q = c
            j = i + 1
            while j < n:
                if src[j] == '\\':
                    j += 2
                    continue
                if src[j] == q:
                    break
                j += 1
            out.append('""')
            i = j + 1
            continue
        out.append(c)
        i += 1
    return ''.join(out)


bad = 0
for f in files:
    s = strip(open(f, encoding='utf-8').read())
    for o, c in [('{', '}'), ('(', ')'), ('[', ']')]:
        if s.count(o) != s.count(c):
            print('  括号不平衡 %s %s=%d %s=%d' % (os.path.basename(f), o, s.count(o), c, s.count(c)))
            bad += 1
print('括号不平衡:', bad)

# tr() 落在不可组合的 lambda 里（允许 remember(...) 之外，onClick = / {\n 都算）
BADL = re.compile(r'(remember\s*(\([^)]*\))?|derivedStateOf|LaunchedEffect|DisposableEffect|SideEffect|'
                  r'onClick|onValueChange|onDismiss|onConfirm|onCancel|onLongClick|rememberCoroutineScope)'
                  r'\s*=?\s*$')
hits = 0
for f in files:
    src = open(f, encoding='utf-8').read()
    i, n = 0, len(src)
    stack = []
    in_str = None
    in_lc = in_bc = False
    while i < n:
        c = src[i]
        if in_lc:
            if c == '\n':
                in_lc = False
            i += 1
            continue
        if in_bc:
            if src.startswith('*/', i):
                in_bc = False
                i += 2
                continue
            i += 1
            continue
        if in_str:
            if c == '\\':
                i += 2
                continue
            if c == in_str:
                in_str = None
            i += 1
            continue
        if src.startswith('//', i):
            in_lc = True
            i += 2
            continue
        if src.startswith('/*', i):
            in_bc = True
            i += 2
            continue
        if c in '"\'':
            in_str = c
            i += 1
            continue
        if c == '{':
            stack.append(re.sub(r'\s+', ' ', src[max(0, i - 70):i]).strip())
            i += 1
            continue
        if c == '}':
            if stack:
                stack.pop()
            i += 1
            continue
        if src.startswith('tr(R.string', i):
            hit = [p for p in stack if BADL.search(p)]
            if hit:
                print('  tr() 在不可组合 lambda 里 %s:%d  <- %s'
                      % (os.path.basename(f), src.count('\n', 0, i) + 1, hit[-1][-30:]))
                hits += 1
        i += 1
print('tr() 位置可疑:', hits)

for p in (SP, EN):
    raw = open(p, encoding='utf-8').read()
    bad = []
    for body in re.findall(r'<string[^>]*>(.*?)</string>', raw, re.S):
        if "'" in body and "\\'" not in body:
            bad.append(('裸单引号', body[:36]))
        if re.search(r'%(?!\d+\$[sd]|%)', body):
            bad.append(('%格式', body[:36]))
        if '&' in body and not re.search(r'&(amp|lt|gt|quot|apos|#\d+);', body):
            bad.append(('裸&', body[:36]))
        if '\n' in body:
            bad.append(('真实换行', body[:36]))
    print(os.path.basename(os.path.dirname(p)), '转义:', bad or 'OK')