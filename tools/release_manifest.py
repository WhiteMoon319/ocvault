"""Build the stable feed from the signed APK, never from a branch head."""
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

PACKAGE = 'com.whitemoon319.ocvault'
CERT = '0fe306f66bc438b541986a90259634dccc271dae8eb31506514983f6446c6d75'


def inspect(tools, apk, version, code, notes):
    if not re.fullmatch(r'(?:0|[1-9]\d{0,8})(?:\.(?:0|[1-9]\d{0,8})){2}', version, re.ASCII):
        raise ValueError('not a stable tag')
    if not notes.strip() or len(notes.encode()) > 32000 or not 0 < apk.stat().st_size <= 128 * 1024**2:
        raise ValueError('empty or oversized release')
    if apk.name != f'chisu-{version}.apk' or not 0 < code <= 2100000000:
        raise ValueError('invalid release identity')
    certs = subprocess.check_output([tools / 'apksigner', 'verify', '--print-certs', apk], text=True)
    if re.findall(r'^Signer #\d+ certificate SHA-256 digest: (\S+)', certs, re.M) != [CERT]:
        raise ValueError('unexpected release certificate')
    info = subprocess.check_output([tools / 'aapt2', 'dump', 'badging', apk], text=True)
    expected = f"package: name='{PACKAGE}' versionCode='{code}' versionName='{version}'"
    if not info.startswith(expected) or 'application-debuggable' in info or 'testOnly' in info:
        raise ValueError('APK identity mismatch')
    return dict(schema=1, channel='stable', packageName=PACKAGE, versionName=version,
                versionCode=code, notes=notes, size=apk.stat().st_size,
                sha256=hashlib.sha256(apk.read_bytes()).hexdigest(), certificate=CERT)


if __name__ == '__main__':
    tools, file, name, code, notes = sys.argv[1:]
    apk = Path(file)
    manifest = inspect(Path(tools), apk, name, int(code), Path(notes).read_text(encoding='utf-8'))
    content = json.dumps(manifest, ensure_ascii=False).encode('utf-8')
    if len(content) > 65536:
        raise ValueError('release manifest exceeds 64 KiB')
    apk.with_name('update.json').write_bytes(content)
