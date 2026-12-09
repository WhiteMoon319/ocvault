"""strings.xml 静态体检：aapt 会因为这些东西直接报错。"""
import os as _os
# 仓库根 = tools/ 的上一级。这样不论从哪个工作目录调用都能找到 app/src。
_os.chdir(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))))
import os
import re
import xml.etree.ElementTree as ET

ROOT = 'app/src/main/res'
FILES = [os.path.join(ROOT, 'values/strings.xml'), os.path.join(ROOT, 'values-en/strings.xml')]

for p in FILES:
    print('=' * 8, p)
    raw = open(p, encoding='utf-8').read()
    # 1) XML 是否能解析
    try:
        ET.fromstring(re.sub(r'<\?xml[^>]*\?>', '', raw))
        print('XML 解析: OK')
    except Exception as e:
        print('XML 解析: FAIL ->', e)

    body = re.findall(r'<string[^>]*>(.*?)</string>', raw, re.S)
    problems = []
    for i, s in enumerate(body):
        if "'" in s and "\\'" not in s:
            problems.append(('未转义单引号', s[:60]))
        if '"' in s and '\\"' not in s:
            problems.append(('未转义双引号', s[:60]))
        if '&' in s and not re.search(r'&(amp|lt|gt|quot|apos|#\d+);', s):
            problems.append(('裸 &', s[:60]))
        if re.search(r'%(?!\d+\$[sd]|%)', s):
            problems.append(('% 非占位符格式', s[:60]))
        if '<' in s or '>' in s:
            problems.append(('裸尖括号', s[:60]))
        if '...' in s:
            problems.append(('三连点(应使用…或转义)', s[:60]))
    print('字符串条目:', len(body))
    if problems:
        for k, v in problems:
            print('  [%s] %s' % (k, v))
    else:
        print('转义检查: OK')

    # 2) 资源名合法性
    names = re.findall(r'<string\s+name="([^"]+)"', raw)
    illegal = [n for n in names if not re.fullmatch(r'[a-z_][a-z0-9_]*', n)]
    print('非法资源名:', illegal or 'OK')