#!/usr/bin/env python3
"""Run the installed PC launcher on a display (use xvfb-run on Linux CI)."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from xml.etree import ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / 'loader-pc/build/install/spd-pc'
GAME = ROOT / 'build/vanilla/spd-4.0.2.jar'
PROBE = ROOT / 'loader-pc/smoke-mod/build/libs/smoke-mod.jar'
DEMO = ROOT / 'example-mods/pc-demo/build/libs/pc-demo.jar'
API = ROOT / 'example-mods/api-demo/build/libs/api-demo.jar'
REVISED_TEXTURE = ROOT / 'example-mods/hero-demo/src/main/resources/textures/wayfarer_spear.png'


def properties(path):
    return {e.attrib['key']: e.text for e in ET.parse(path).findall('entry')}


def write_api_revision(path):
    revised = {
        'lang/items.properties': b'lantern_blade.name=refreshed blade\n',
        'textures/lantern_blade.png': REVISED_TEXTURE.read_bytes(),
    }
    with ZipFile(API) as original, ZipFile(path, 'w') as revision:
        for entry in original.namelist():
            revision.writestr(entry, revised[entry] if entry in revised else original.read(entry))


with tempfile.TemporaryDirectory(prefix='spd pc smoke ') as temp:
    work = Path(temp)
    (work / GAME.name).symlink_to(GAME)
    env = dict(os.environ, XDG_DATA_HOME=str(work / 'xdg'), ALSOFT_DRIVERS='null')
    for demo, name, weapon in [(False, 'plain', False), (True, 'modded', True),
                                (False, 'modded', True), (True, 'modded', True)]:
        instance = work / name
        refresh = demo and not instance.exists()
        if not instance.exists():
            (instance / 'config').mkdir(parents=True)
            (instance / 'mods').mkdir()
            shutil.copy(PROBE, instance / 'mods')
            # Use the normal welcome -> title transition for returning players.
            (instance / 'config/settings.xml').write_text('''<?xml version="1.0"?>
<!DOCTYPE properties SYSTEM "http://java.sun.com/dtd/properties.dtd">
<properties><entry key="version">922</entry><entry key="intro">false</entry>
<entry key="news">false</entry><entry key="updates">false</entry></properties>''')
        if demo:
            shutil.copy(DEMO, instance / 'mods')
            shutil.copy(API, instance / 'mods')
            if refresh:
                write_api_revision(instance / 'api-demo-revision.jar')
        elif weapon:
            (instance / 'mods' / DEMO.name).unlink()
            (instance / 'mods' / API.name).unlink()
        env['JAVA_OPTS'] = (f'"-Dspd.gamedir={instance}" "-Duser.home={work / "home"}" '
                            f'-Dspd.smoke.demo={str(demo).lower()} -Dspd.smoke.weapon={str(weapon).lower()}')
        if demo:
            env['JAVA_OPTS'] += f' "-Dspd.gameJar={GAME}"'
        try:
            result = subprocess.run([DIST / 'bin/spd-pc'], cwd=work, env=env,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=90)
        except subprocess.TimeoutExpired as error:
            print((error.stdout or b'').decode(errors='replace'), flush=True)
            raise
        print(result.stdout, flush=True)
        result.check_returncode()
        if f'SPD smoke passed: {name},' not in result.stdout:
            raise RuntimeError('Game exited without reaching TitleScene')
        if weapon and ('SPD weapon round-trip passed: ' + ('lantern blade' if demo else 'missing mod')) not in result.stdout:
            raise RuntimeError('Registered weapon did not round-trip')
        if refresh and 'SPD live sprite and text refresh passed' not in result.stdout:
            raise RuntimeError('Existing sprite did not reload its texture')
        if not (instance / 'logs/fabricloader.log').stat().st_size:
            raise RuntimeError('Missing instance log')
    for name in ('plain', 'modded'):
        base = work / name
        if (properties(base / 'config/settings.xml').get('spd_smoke_instance') != name
                or properties(base / 'config/probe.xml').get('instance') != name):
            raise RuntimeError(f'Preferences not isolated: {name}')
    if (work / 'xdg/.shatteredpixel').exists():
        raise RuntimeError('Vanilla data directory was touched')
