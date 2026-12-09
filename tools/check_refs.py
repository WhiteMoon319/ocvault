# -*- coding: utf-8 -*-
"""检查「项目自己的 Composable 被调用、但定义已经不在了」。

来历很具体：把 SettingsScreen 的一部分代码按区间删掉、挪进 DesignSystem 时，
`AccountSection` 与 `LoginDialog` 的**定义**被一起删了，而调用点还在 —— 编译报
Unresolved reference，但这要在用户手动构建时才会暴露。

verify.py 抓不到这类问题：它查的是 i18n、括号、tr() 位置，都是「文本形状」；
而这是「符号是否存在」，需要把定义集合和调用集合做差集。

规则刻意收窄，避免噪声：只看首字母大写、且以常见 UI 后缀结尾的调用
（Section / Dialog / Row / Group / Screen / Card / Bar / Host / Layer / State）。
库里的同名 API 进白名单。
"""
import os as _os
# 仓库根 = tools/ 的上一级。这样不论从哪个工作目录调用都能找到 app/src。
_os.chdir(_os.path.dirname(_os.path.dirname(_os.path.abspath(__file__))))
import os
import re
import sys

ROOT = 'app/src/main/java'
SUFFIXES = ('Section', 'Dialog', 'Row', 'Group', 'Screen', 'Card', 'Bar',
            'Host', 'Layer', 'State', 'Chip', 'Tile', 'Item', 'Dot', 'Badge')

CALL = re.compile(r'(?<![\w.])([A-Z]\w*(?:' + '|'.join(SUFFIXES) + r'))\s*\(')
# 顶层函数的定义。要兼容带接收者的扩展函数：`fun BoxScope.Layer(…`
DEF_FUN = re.compile(r'^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public |private |internal |protected )*'
                     r'fun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?([A-Za-z_]\w*)\s*\(', re.M)
# 类 / 对象 / 接口：`DiffRow(...)` 这种是构造调用，不是「引用缺失」
DEF_TYPE = re.compile(r'^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public |private |internal |protected |abstract |sealed |open |data |enum |value |annotation |inner )*'
                      r'(?:class|object|interface)\s+(\w+)', re.M)
IMPORT = re.compile(r'^import\s+[\w.]*?(\w+)\s*$', re.M)

# Compose / Material 自带、后缀恰好撞上的名字
WHITELIST = {
    'AlertDialog', 'BasicAlertDialog', 'DatePickerDialog',
    'DropdownMenuItem', 'BottomAppBar', 'TopAppBar', 'SmallTopAppBar',
    'CenterAlignedTopAppBar', 'MediumTopAppBar', 'LargeTopAppBar',
    'PlaceholderState', 'SnackbarHost', 'ModalBottomSheet',
    'Card', 'OutlinedCard', 'ElevatedCard', 'Surface',
    'NavigationBar', 'NavigationBarItem', 'ListItem', 'FlexBox',
}


def kt_files():
    for base, _, names in os.walk(ROOT):
        for n in names:
            if n.endswith('.kt'):
                yield os.path.join(base, n)


def strip_noise(text):
    """去掉注释与字符串，别让注释里的示例代码算成调用。"""
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)
    text = re.sub(r'//[^\n]*', '', text)
    text = re.sub(r'"""[\s\S]*?"""', '""', text)
    text = re.sub(r'"(?:[^"\\\n]|\\.)*"', '""', text)
    return text


def main():
    files = list(kt_files())
    defined = set()
    imported_by_file = {}
    texts = {}
    for f in files:
        raw = open(f, encoding='utf-8').read()
        clean = strip_noise(raw)
        texts[f] = clean
        defined |= set(DEF_FUN.findall(clean)) | set(DEF_TYPE.findall(clean))
        imported_by_file[f] = set(IMPORT.findall(raw))

    problems = []
    for f, text in texts.items():
        for name in CALL.findall(text):
            if name in defined or name in WHITELIST or name in imported_by_file[f]:
                continue
            problems.append((f, name))

    if problems:
        print('引用缺失（调用了但找不到定义 / import）：')
        for f, name in problems:
            print(f'  {f}: {name}')
        return 1

    print('引用缺失: none')
    return 0


if __name__ == '__main__':
    sys.exit(main())