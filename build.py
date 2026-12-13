"""Build Java 21 production Fabric jar with intermediary mappings and replaceable JLayer dependency."""
from pathlib import Path
import json, os, subprocess, zipfile, hashlib, struct, zlib, shutil

ROOT = Path(__file__).resolve().parent
JAVA_HOME = Path(os.environ.get('STARLIGHT_JAVA_HOME', r'D:\DevEco Studio\jbr'))
MC = Path(os.environ.get('STARLIGHT_MC_LIBRARIES', r'D:\.minecraft\libraries'))
LIB = Path(os.environ.get('STARLIGHT_BUILD_LIB', r'D:\ftbwork\build\lib'))
OUT = ROOT / 'build'
CLASSES = OUT / 'classes'
if CLASSES.exists(): shutil.rmtree(CLASSES)
CLASSES.mkdir(parents=True, exist_ok=True)
CP = [LIB / 'mc-intermediary.jar', LIB / 'sponge-mixin.jar', ROOT / 'gson-2.10.1.jar', ROOT / 'jlayer-1.0.1.jar',
      LIB / 'fapi' / 'META-INF' / 'jars' / 'fabric-key-binding-api-v1-0.116.17.jar',
      MC / 'net' / 'fabricmc' / 'fabric-loader' / '0.19.3' / 'fabric-loader-0.19.3.jar']
for relative in [
    'org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar',
    'org/lwjgl/lwjgl-glfw/3.3.3/lwjgl-glfw-3.3.3.jar',
    'com/google/guava/guava/32.1.2-jre/guava-32.1.2-jre.jar',
    'org/joml/joml/1.10.5/joml-1.10.5.jar',
    'it/unimi/dsi/fastutil/8.5.12/fastutil-8.5.12.jar',
    'org/slf4j/slf4j-api/2.0.9/slf4j-api-2.0.9.jar',
    'com/mojang/brigadier/1.3.10/brigadier-1.3.10.jar',
]:
    CP.append(MC / relative)
missing = [str(p) for p in CP if not p.is_file()]
if missing: raise SystemExit('Missing dependencies: ' + ', '.join(missing))
sources = sorted((ROOT / 'src').rglob('*.java'))
args = ['--release', '21', '-encoding', 'UTF-8', '-proc:none', '-cp', ';'.join(str(p) for p in CP), '-d', str(CLASSES)]
subprocess.run([str(JAVA_HOME / 'bin/javac.exe'), *args, *(str(p) for p in sources)], check=True)
print('Compiled', len(sources), 'source files')

# Keep the LGPL decoder in a separate, replaceable nested library, not shaded into our classes.
nested = OUT / 'starlight-jlayer-1.0.1.jar'
with zipfile.ZipFile(ROOT / 'jlayer-1.0.1.jar') as original, zipfile.ZipFile(nested, 'w', zipfile.ZIP_DEFLATED) as z:
    for entry in original.infolist():
        if entry.is_dir(): continue
        z.writestr(entry, original.read(entry.filename))
    z.writestr('fabric.mod.json', json.dumps({
        'schemaVersion': 1, 'id': 'starlight_jlayer', 'version': '1.0.1',
        'name': 'JLayer (Starlight audio decoder)', 'environment': 'client',
        'license': 'LGPL-2.1-or-later',
        'description': 'Unmodified JavaZoom JLayer decoder. Separately replaceable LGPL library.'
    }))
    for name in ['COPYING-JLAYER.txt', 'THIRD-PARTY-NOTICES.txt']:
        path = ROOT / 'res' / name
        if path.exists(): z.write(path, name)

# Generate a transparent 64px icon: dark rounded tile, orbit, musical note.
size = 64
pixels = bytearray()
for y in range(size):
    pixels.append(0)
    for x in range(size):
        dx = max(9-x, 0, x-54); dy = max(9-y, 0, y-54)
        inside = dx*dx + dy*dy < 82
        r,g,b,a = (15, 23, 39, 255) if inside else (0,0,0,0)
        orbit = abs(((x-32)/26)**2 + ((y-32)/20)**2 - 1) < .09
        note = (35 <= x <= 39 and 14 <= y <= 43) or (38 <= x <= 49 and 14 <= y <= 19) or ((x-30)/10)**2+((y-43)/7)**2 < 1
        if orbit and inside: r,g,b,a = (77,111,159,255)
        if note: r,g,b,a = (125,219,235,255)
        pixels.extend((r,g,b,a))
def chunk(name, data):
    return struct.pack('>I',len(data))+name+data+struct.pack('>I',zlib.crc32(name+data)&0xffffffff)
icon = b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',size,size,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(bytes(pixels)))+chunk(b'IEND',b'')
version = json.loads((ROOT / 'res' / 'fabric.mod.json').read_text(encoding='utf-8'))['version']
jar = OUT / f'starlight-player-{version}+fabric1.21.1.jar'
with zipfile.ZipFile(jar, 'w', zipfile.ZIP_DEFLATED) as z:
    for file in sorted(CLASSES.rglob('*.class')): z.write(file,file.relative_to(CLASSES).as_posix())
    for file in sorted((ROOT / 'res').rglob('*')):
        if file.is_file(): z.write(file,file.relative_to(ROOT / 'res').as_posix())
    z.writestr('assets/starlight_player/icon.png',icon)
    z.write(nested,'META-INF/jars/'+nested.name)
with zipfile.ZipFile(jar) as z:
    assert z.testzip() is None
    metadata = json.loads(z.read('fabric.mod.json'))
    mixins = json.loads(z.read('starlight_player.mixins.json'))
    for name in mixins.get('client', []) + mixins.get('mixins', []):
        entry = mixins['package'].replace('.', '/') + '/' + name + '.class'
        data = z.read(entry)
        assert int.from_bytes(data[6:8], 'big') == 65
    assert metadata['environment'] == 'client'
print('Built:', jar)
print('SHA256:', hashlib.sha256(jar.read_bytes()).hexdigest())
