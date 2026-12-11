from pathlib import Path
import json

root = Path(__file__).parent
source = root / 'src'
output = root / 'build'
output.mkdir(exist_ok=True)
core = (source / 'core.js').read_text(encoding='utf-8')
startup = (source / 'startup.js').read_text(encoding='utf-8')
bridge = (source / 'bridge.js').read_text(encoding='utf-8')
interface = (source / 'interface.js').read_text(encoding='utf-8')
html = (source / 'interface.html').read_text(encoding='utf-8')
html = html.replace('<script src="startup.js"></script>', '<script>' + startup + '</script>')
html = html.replace('<script src="core.js"></script>', '<script>' + core + '</script>')
html = html.replace('<script src="bridge.js"></script>', '<script>' + bridge + '</script>')
html = html.replace('<script src="interface.js"></script>', '<script>' + interface + '</script>')
(output / 'preview.html').write_text(html, encoding='utf-8')
version = json.loads((root / 'package.json').read_text(encoding='utf-8'))['version']
bundle = 'const DAYLIST_VERSION = ' + json.dumps(version) + ';\n' + core + '\nconst DAYLIST_HTML = ' + json.dumps(html, ensure_ascii=False) + ';\n'
bundle += (source / 'runtime.js').read_text(encoding='utf-8')
(output / 'Daylist_iOS.js').write_text(bundle, encoding='utf-8')
(root / 'Daylist_iOS.js').write_text(bundle, encoding='utf-8')
print('Built Daylist_iOS.js and preview.html')
