#!/usr/bin/env python3
"""Convert one trusted API Mod JAR into a read-only ART archive, keeping its assets."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED


def package(source, output, api, sdk):
    if source == output:
        raise ValueError('Choose a distinct output path')
    java_home = os.environ.get('JAVA_HOME')
    java = str(Path(java_home) / 'bin/java') if java_home else 'java'
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as temp, ZipFile(source) as jar:
        areas = set(jar.namelist())
        if ('spd.mod.json' not in areas or 'fabric.mod.json' in areas
                or any(re.fullmatch(r'classes\d*\.dex', name) for name in areas)):
            raise ValueError('Input must be a pure API JVM mod JAR with spd.mod.json and no existing DEX')
        work = Path(temp)
        subprocess.run([java, '-cp', str(sdk / 'build-tools/36.0.0/lib/d8.jar'), 'com.android.tools.r8.D8',
                        '--min-api', '21', '--lib', str(sdk / 'platforms/android-36/android.jar'),
                        '--classpath', str(api), '--output', str(work), str(source)], check=True)
        dex = sorted(work.glob('classes*.dex'))
        if not dex:
            raise RuntimeError('D8 produced no DEX files')
        packed = work / 'mod.jar'
        with ZipFile(packed, 'w', compression=ZIP_DEFLATED) as archive:
            for entry in jar.infolist():
                if not entry.is_dir() and not entry.filename.endswith('.class') and not entry.filename.startswith('META-INF/'):
                    archive.writestr(ZipInfo(entry.filename), jar.read(entry), compress_type=ZIP_DEFLATED)
            for item in dex:
                archive.write(item, item.name)
        packed.chmod(0o444)
        packed.replace(output)
    print(output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('input', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--api', type=Path, default=Path(__file__).resolve().parents[1] / 'spd-api/build/libs/spd-api.jar')
    args = parser.parse_args()
    sdk_root = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk_root:
        parser.error('set ANDROID_HOME to the Android SDK root (Platform 36 and Build Tools 36.0.0)')
    package(args.input.resolve(), args.output.resolve(), args.api.resolve(), Path(sdk_root))
