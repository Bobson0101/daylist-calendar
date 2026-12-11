from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1]
ignored = {'.git', '.gradle', 'build', 'node_modules', '.wrangler', '__pycache__', '.idea'}
files = [p for p in root.rglob('*') if p.is_file() and not any(x in ignored for x in p.relative_to(root).parts)]
errors = []
for path in files:
    relative = path.relative_to(root).as_posix()
    if path.name in {'local.properties', '.env', '.dev.vars', 'state-v1.json', 'installation-id.txt'} or path.suffix.lower() in {'.keystore', '.jks', '.p12', '.pfx', '.pem', '.key', '.apk', '.aab', '.db', '.sqlite', '.sqlite3'}:
        errors.append('Private or generated file: ' + relative)
    try:
        text = path.read_text(encoding='utf-8')
    except (UnicodeDecodeError, ValueError):
        continue
    patterns = [r'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----', r'gh[pousr]_[A-Za-z0-9]{30,}', r'github_pat_[A-Za-z0-9_]{30,}', r'AKIA[0-9A-Z]{16}']
    if any(re.search(pattern, text) for pattern in patterns):
        errors.append('Possible credential: ' + relative)
    if path.suffix == '.md':
        for link in re.findall(r'[]][(]([^)]+)[)]', text):
            target = link.split('#', 1)[0]
            if not target or '://' in target or target.startswith('mailto:'):
                continue
            if not (path.parent / target).exists():
                errors.append('Broken relative link: ' + relative + ' -> ' + target)
for name in ['README.md', 'LICENSE', '.gitignore', '.gitattributes', '.github/workflows/ci.yml', 'android/gradle/wrapper/gradle-wrapper.jar', 'ios/Daylist_iOS.js', 'server/Cloudflare_Worker.txt']:
    if not (root / name).is_file():
        errors.append('Missing file: ' + name)
worker = (root / 'server/src/worker.mjs').read_text(encoding='utf-8')
if worker.replace('export async function ', 'async function ').strip() != (root / 'server/Cloudflare_Worker.txt').read_text(encoding='utf-8').strip():
    errors.append('Dashboard Worker differs from source')
sql = '\n\n'.join((root / 'server/migrations' / name).read_text(encoding='utf-8').strip() for name in ['0001_initial.sql', '0002_scheduled.sql'])
if sql != (root / 'server/Cloudflare_Database.txt').read_text(encoding='utf-8').strip():
    errors.append('Dashboard SQL differs from migrations')
built = root / 'ios/build/Daylist_iOS.js'
if not built.is_file():
    errors.append('Build iOS first: python3 ios/build.py')
elif built.read_bytes() != (root / 'ios/Daylist_iOS.js').read_bytes():
    errors.append('Standalone iOS script is stale')
if errors:
    print('\n'.join(errors))
    sys.exit(1)
print('Repository checks passed; inspected ' + str(len(files)) + ' files.')
