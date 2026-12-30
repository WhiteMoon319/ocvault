"""One-off v3.0.0 release. Only the verified public files may reach the mirror or Actions archive."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from datetime import datetime

TAG = 'v3.0.0'
TITLE = '尺素寸心 v3.0.0'
FILES = ('chisu-3.0.0.apk', 'mapping-3.0.0.zip', 'update.json')
MIDNIGHT = datetime.fromisoformat('2027-01-01T00:00:00+08:00').timestamp()


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def command(*args):
    return subprocess.check_output(args, text=True, timeout=180).strip()


def api(path, *args):
    return json.loads(command('gh', 'api', f'repos/{os.environ["GITHUB_REPOSITORY"]}/{path}', *args))


def output(name, value):
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as stream:
        print(f'{name}={value}', file=stream)


def digest(data):
    return 'sha256:' + hashlib.sha256(data).hexdigest()


def check_files(receipt):
    for name in FILES:
        data = (Path('out') / name).read_bytes()
        require(data and digest(data) == receipt['assets'][name], f'文件校验失败 {name}')


def verify(receipt):
    tag = api(f'git/ref/tags/{TAG}')
    require(tag['object']['sha'] == receipt['tag'], '正式标签已移动，停止发布')
    release = api(f'releases/{receipt["id"]}')
    require(release['id'] == receipt['id'] and release['tag_name'] == TAG and not release['prerelease']
            and release['name'] == TITLE, 'Release 身份不匹配')
    body = release['body'].replace('\r\n', '\n').strip().encode()
    require(digest(body) == receipt['notes'], '发布说明已改变')
    assets = release['assets']
    require(len(assets) == len(FILES) and all(a['state'] == 'uploaded' for a in assets)
            and {a['name']: a['digest'] for a in assets} == receipt['assets'], '附件不完整或摘要已改变')
    return release


def prepare():
    require(os.environ['TAG'] == TAG, '仅供 v3.0.0 使用')
    notes = Path('notes.md').read_text(encoding='utf-8')
    paths = [Path('out') / name for name in FILES]
    manifest = json.loads(paths[-1].read_bytes())
    assets = {p.name: digest(p.read_bytes()) for p in paths}
    require(manifest['versionName'] == '3.0.0' and manifest['channel'] == 'stable'
            and manifest['versionCode'] == int(os.environ['VERSION_CODE']) and manifest['notes'] == notes
            and 'sha256:' + manifest['sha256'] == assets[FILES[0]], '正式更新清单与本次构建不符')
    receipt = dict(tag=command('git', 'rev-parse', f'refs/tags/{TAG}'), assets=assets,
                   notes=digest(notes.strip().encode()), code=manifest['versionCode'])
    check_files(receipt)
    # A draft is not always visible through GET /releases/tags/{tag}.
    def matches():
        return command('gh', 'api', f'repos/{os.environ["GITHUB_REPOSITORY"]}/releases?per_page=100',
                       '--paginate', '--jq', f'.[] | select(.tag_name == "{TAG}") | .id').splitlines()

    ids = matches()
    if not ids:
        require(time.time() < MIDNIGHT, '已过元旦零点，未创建新的定时发布')
        command('gh', 'release', 'create', TAG, '--draft', '--verify-tag', '--title', TITLE,
                '--notes-file', 'notes.md', *map(str, paths))
        ids = matches()
    require(len(ids) == 1, '未找到唯一草稿，请核对 Releases，勿重复上传')
    receipt['id'] = int(ids[0])
    require(verify(receipt)['draft'] is True, '该版本已公开，不覆盖已有发布')
    output('receipt', json.dumps(receipt, separators=(',', ':')))
    output('source', command('git', 'rev-parse', 'HEAD'))
    print(f'已核对 {TAG} 草稿 {ids[0]} 与三个附件。取消工作流可停止自动公开。')


def wait_until(target):
    while (remaining := target - time.time()) > 0:
        time.sleep(min(remaining, 60))


def publish(receipt):
    release = verify(receipt)
    if release['draft'] is True:
        remaining = MIDNIGHT - time.time()
        require(remaining <= 5 * 3600, '距零点超过五小时，请于北京时间 19:00 后重跑 publish-300 任务')
        require(remaining > 0, '开始等待时已过零点，保留草稿供人工核对')
        print('等待北京时间 2027-01-01 00:00，届时请求公开 v3.0.0')
        wait_until(MIDNIGHT - 15)
        require(verify(receipt)['draft'] is True, '等待期间发布状态已改变')
        wait_until(MIDNIGHT)
        require(MIDNIGHT <= time.time() < MIDNIGHT + 300, '已错过发布窗口，保留草稿供人工核对')
        release = api(f'releases/{receipt["id"]}', '--method', 'PATCH', '-F', 'draft=false', '-f', 'make_latest=true')
    # On a failed mirror refresh, rerun this job without uploading or publishing again.
    require(release['draft'] is False and release['published_at'] and time.time() >= MIDNIGHT, '尚未确认正式公开')
    require(verify(receipt)['draft'] is False, '公开版本校验失败')
    output('published', receipt['id'])
    print(f'{TAG} 已公开，GitHub 记录时间 {release["published_at"]}')
    command('gh', 'release', 'download', TAG, '--dir', 'out', *(arg for f in FILES for arg in ('--pattern', f)))
    check_files(receipt)
    output('version_code', receipt['code'])


if __name__ == '__main__':
    if sys.argv[1:] == ['prepare']:
        prepare()
    elif sys.argv[1:] == ['publish']:
        publish(json.loads(os.environ['RECEIPT']))
    else:
        raise SystemExit('usage: new_year_release.py prepare | publish')
