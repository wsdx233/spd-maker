from pathlib import Path
import re
from zipfile import ZipFile


out = Path('build/vanilla')
launcher = 'com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopLauncher'
with ZipFile(out / 'spd-4.0.2.jar') as jar:
    manifest = jar.read('META-INF/MANIFEST.MF').decode().replace('\r\n', '\n')
    main_section = manifest.replace('\n ', '').split('\n\n', 1)[0].splitlines()
    for attribute in (f'Main-Class: {launcher}', 'Specification-Version: 4.0.2',
                      'Implementation-Version: 922'):
        if attribute not in main_section:
            raise SystemExit(f'Missing JAR manifest attribute: {attribute}')
    with jar.open(launcher.replace('.', '/') + '.class') as entry:
        if entry.read(4) != b'\xca\xfe\xba\xbe':
            raise SystemExit('Invalid SPD launcher class')

with ZipFile(out / 'spd-4.0.2-debug.apk') as apk:
    with apk.open('classes.dex') as dex:
        if dex.read(4) != b'dex\n':
            raise SystemExit('Invalid APK classes.dex')
    natives = [n for n in apk.namelist() if re.fullmatch(r'lib/[^/]+/libgdx\.so', n)]
    if not natives:
        raise SystemExit('Missing GDX native library in APK')
    for name in natives:
        with apk.open(name) as library:
            if library.read(4) != b'\x7fELF':
                raise SystemExit(f'Invalid native library: {name}')
