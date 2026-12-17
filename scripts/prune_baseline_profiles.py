#!/usr/bin/env python3
"""Drop baseline/startup profile lines that refer to classes the app no longer ships.

A class is kept when it is defined in the debug APK (app sources, generated code and every
runtime dependency, unobfuscated), in the platform android.jar, or in a boot-classpath package
that android.jar doesn't expose (sun/, dalvik/, libcore/). Every class named on a line
is checked, so rules for deleted app classes, removed dependencies (for example an SDK whose
module was dropped) and obfuscated names such as `La/a;` are all removed, while rules for
library classes that still ship are kept. Lines matching the EXCLUDE pattern of
gen_baseline_profiles.sh (debug-only packages) are removed too.

Build the APK first: ./gradlew :app:assembleDebug
Usage: scripts/prune_baseline_profiles.py <repo root> <debug apk> [--android-jar <path>] [--dry-run]
"""
import glob
import os
import re
import struct
import sys
import zipfile


def uleb128(data, pos):
    result = shift = 0
    while True:
        b = data[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if b < 0x80:
            return result, pos
        shift += 7


def dex_classes(data):
    """Descriptors (`Lfoo/Bar;`) of the classes defined in one dex file."""
    string_ids_off, = struct.unpack_from('<I', data, 0x3C)
    type_ids_off, = struct.unpack_from('<I', data, 0x44)
    class_defs_size, class_defs_off = struct.unpack_from('<II', data, 0x60)
    names = set()
    for i in range(class_defs_size):
        type_idx, = struct.unpack_from('<I', data, class_defs_off + i * 32)
        string_idx, = struct.unpack_from('<I', data, type_ids_off + type_idx * 4)
        string_off, = struct.unpack_from('<I', data, string_ids_off + string_idx * 4)
        length, pos = uleb128(data, string_off)
        names.add(data[pos:pos + length].decode('utf-8', 'replace'))
    return names


def apk_classes(apk):
    names = set()
    with zipfile.ZipFile(apk) as z:
        for entry in z.namelist():
            if re.fullmatch(r'classes\d*\.dex', entry):
                names |= dex_classes(z.read(entry))
    return names


def jar_classes(jar):
    with zipfile.ZipFile(jar) as z:
        return {'L' + n[:-len('.class')] + ';' for n in z.namelist() if n.endswith('.class')}


def default_android_jar(root):
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    gradle = open(os.path.join(root, 'app/build.gradle.kts'), encoding='utf-8').read()
    m = re.search(r'release\((\d+)\)', gradle) or re.search(r'compileSdk\s*=\s*(\d+)', gradle)
    if not sdk or not m:
        sys.exit('Set ANDROID_HOME or pass --android-jar')
    return os.path.join(sdk, 'platforms', f'android-{m.group(1)}', 'android.jar')


def exclude_pattern(root):
    script = open(os.path.join(root, 'scripts/gen_baseline_profiles.sh'), encoding='utf-8').read()
    return re.compile(re.search(r"^EXCLUDE='([^']+)'", script, re.M).group(1))


def main():
    args = [a for a in sys.argv[1:] if a != '--dry-run']
    dry = '--dry-run' in sys.argv
    jar = None
    if '--android-jar' in args:
        i = args.index('--android-jar')
        jar = args[i + 1]
        del args[i:i + 2]
    if len(args) != 2:
        sys.exit(__doc__)
    root, apk = args
    known = apk_classes(apk) | jar_classes(jar or default_android_jar(root))
    exclude = exclude_pattern(root)
    cls_re = re.compile(r'L[\w/$-]+;')
    boot = re.compile(r'L(sun|dalvik|libcore)/')

    for prof in sorted(glob.glob(f'{root}/*/src/main/baselineProfiles/*.txt')):
        lines = open(prof, encoding='utf-8').read().splitlines(keepends=True)
        kept, missing = [], set()
        for line in lines:
            gone = [c for c in cls_re.findall(line) if c not in known and not boot.match(c)]
            if gone or exclude.search(line):
                missing.update(gone or ['(EXCLUDE) ' + cls_re.findall(line)[0]])
            else:
                kept.append(line)
        print(f'{os.path.relpath(prof, root)}: {len(lines) - len(kept)} of {len(lines)} lines dropped')
        if dry:
            packages = sorted({c.rsplit('/', 1)[0] for c in missing})
            for p in packages:
                print('   ', p)
        else:
            open(prof, 'w', encoding='utf-8').write(''.join(kept))


if __name__ == '__main__':
    main()
