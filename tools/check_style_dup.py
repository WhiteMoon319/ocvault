# -*- coding: utf-8 -*-
"""找出中文资源里「白话版与雅言版文案完全相同」的条目。

这类条目意味着：切到白话后看到的仍是雅言词，开关对它是空转，
而且不会报错、不会缺翻译 —— 是最难发现的一种漏。
"""
import os as _os
# 仓库根 = tools/ 的上一级。这样不论从哪个工作目录调用都能找到 app/src。
_os.chdir(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))))
import re
import sys
from collections import OrderedDict

PATH = "app/src/main/res/values/strings.xml"
src = open(PATH, encoding="utf-8").read()

pairs = {}
for m in re.finditer(r'<string name="([^"]+)"[^>]*>(.*?)</string>', src, re.S):
    pairs[m.group(1)] = m.group(2)

same = OrderedDict()
lit_only = []
plain_missing = []

for name, val in pairs.items():
    if name.endswith("_lit"):
        continue
    lit = pairs.get(name + "_lit")
    if lit is None:
        continue
    if val == lit:
        same[name] = val

for name in pairs:
    if name.endswith("_lit") and name[:-4] not in pairs:
        lit_only.append(name)

print("中文条目总数: %d（其中 _lit 版本 %d 条）"
      % (len(pairs), sum(1 for n in pairs if n.endswith("_lit"))))
print()
print("=== 白话与雅言完全相同（%d 条）===" % len(same))
for n, v in same.items():
    print("  %-34s %s" % (n, v))
print()
print("=== 有 _lit 但没有白话版（%d 条）===" % len(lit_only))
for n in lit_only:
    print("  " + n)
