"""Export the shared bridge's ASM and Mixin transformations from an isolated Knot launch."""
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

# The required PC instance mod necessarily transforms DesktopLauncher at audit
# startup. It is not an Android class and is never an input to the kernel build.
DESKTOP = 'com/shatteredpixel/shatteredpixeldungeon/desktop/DesktopLauncher.class'
CORE = 'com/shatteredpixel/shatteredpixeldungeon/'


def main(java, dist, game, output, manifest):
    plan = json.loads(manifest.read_text(encoding='utf-8'))
    mixin_targets = {name + '.class' for module in plan.values() for name in module['mixin']}
    asm_targets = {name + '.class' for module in plan.values() for name in module['asm']}
    with tempfile.TemporaryDirectory(prefix='spd-knot-export-') as directory:
        work = Path(directory)
        patches = work / 'game-patches'
        cmd = [java, '-Djava.awt.headless=true', '-Dspd.audit=true',
               '-Dmixin.debug.export=true', '-Dmixin.debug.export.decompile=false',
               f'-Dspd.gamePatchExport={patches}',
               f'-Dspd.gameJar={game}', f'-Dspd.gamedir={work / "instance"}',
               '-cp', str(dist / 'lib/*'), 'dev.spdmaker.launcher.PcBootstrap']
        result = subprocess.run(cmd, cwd=work, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True)
        print(result.stdout, flush=True)
        result.check_returncode()
        if ('SPD Mixin audit passed' not in result.stdout or
                re.search(r'\[(WARN|ERROR)\] \[FabricLoader/Mixin|Could not force-load',
                          result.stdout, re.IGNORECASE)):
            raise RuntimeError('The bridge must pass the Knot Mixin audit before AOT export')
        classes = work / '.mixin.out/class'
        check_export(classes, mixin_targets | {DESKTOP}, 'Mixin')
        universal = (patches / 'universal-classes.txt').read_text(encoding='utf-8').splitlines()
        if not universal or len(set(universal)) != len(universal):
            raise RuntimeError('Invalid universal ASM export manifest')
        if any(not name.startswith(CORE) or name.startswith((CORE + 'desktop/', CORE + 'android/'))
               or not re.fullmatch(r'[\w$]+(?:/[\w$]+)+', name) for name in universal):
            raise RuntimeError('Universal ASM targets must be shared core classes')
        check_export(patches, asm_targets | {name + '.class' for name in universal}, 'ASM')
        plan['core']['asm'] = sorted(set(plan['core']['asm']) | set(universal))
        if output.exists():
            shutil.rmtree(output)
        for module, targets in plan.items():
            for name in sorted(set(targets['mixin']) | set(targets['asm'])):
                path = name + '.class'
                dest = output / module / path
                dest.parent.mkdir(parents=True, exist_ok=True)
                # Mixin sees (and incorporates) the preceding GamePatch output.
                source = classes if name in targets['mixin'] else patches
                shutil.copyfile(source / path, dest)
        (output / 'targets.json').write_text(json.dumps(plan, sort_keys=True) + '\n', encoding='utf-8')


def check_export(source, expected, kind):
    exported = {file.relative_to(source).as_posix() for file in source.rglob('*.class')}
    if exported != expected:
        raise RuntimeError(f'Unexpected {kind} export: missing {expected-exported}, extra {exported-expected}')


if __name__ == '__main__':
    main(*(Path(arg).resolve() for arg in sys.argv[1:]))
