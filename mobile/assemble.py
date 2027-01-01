"""Overlay the reobfuscated additions without replacing the existing game code."""
import json, struct, zlib, zipfile
from pathlib import Path

base = Path('tornadomod-1.20.1-1.7.1-updated.jar')
addon = Path('project/build/libs/tornadomod-1.20.1-1.7.3-mobile.jar')
out = Path('dist/tornadomod-1.20.1-1.7.3-mobile.jar')
out.parent.mkdir(exist_ok=True)
assets = 'assets/tornadomod/'
classes = 'com/stormlab/tornado/mobile/'

def icon():
    def u(n): return struct.pack('>I', n)
    def chunk(tag, data): return u(len(data))+tag+data+u(zlib.crc32(tag+data))
    buf = bytearray()
    for j in range(32):
        buf.append(0)
        for i in range(32):
            x, y = i-16, j-16
            d = x*x+y*y
            c = 0x456638 if (i+j)%7 else 0x496a3a
            if d in range(50,64) or d in range(162,190) or not x or not y: c = 0x789666
            q = ((x+5)*.24)**2 + ((y+4-x*.46)*.45)**2
            q = min(q, ((x-8)*.42)**2+((y-5+x*.21)*.25)**2)
            q += ((x*19+y*13)%7)*.12
            if q<3: c=0x69bdc0
            if q<1.9: c=0x1c963d
            if q<1.2: c=0x86c828
            if q<.65: c=0xf5d434
            if d<=5: c=0xfef1ce
            if d<=2: c=0xf53031
            if i in (0,31) or j in (0,31): c=0x263d31
            if j<=3 and abs(x)<=j//2: c=0xe1eace
            buf.extend(c.to_bytes(3,'big'))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',u(32)+u(32)+bytes([8,2,0,0,0]))+chunk(b'IDAT',zlib.compress(buf,9))+chunk(b'IEND',b'')

with zipfile.ZipFile(base) as old, zipfile.ZipFile(addon) as new:
    assert not any(n.upper().endswith(('.RSA','.DSA','.SF','.EC')) for n in old.namelist())
    edits = {n:new.read(n) for n in new.namelist() if not n.endswith('/') and n.startswith((assets, 'data/tornadomod/', classes))}
    bindings = {str(p.relative_to('bindings')):p.read_bytes() for p in Path('bindings').rglob('*.class')}
    assert set(bindings) == {'com/stormlab/tornado/'+n+'.class' for n in ('ServerLogic','client/ClientSetup','client/TornadoRenderer','client/InsideFX')}
    edits.update(bindings)
    edits[assets+'textures/block/weather_mat.png'] = icon()
    for locale, name in [('ru_ru','Карта осадков'),('en_us','Weather Radar Map')]:
        path = assets+'lang/'+locale+'.json'
        lang = json.loads(old.read(path)) if path in old.namelist() else {}
        lang['block.tornadomod.weather_mat'] = name
        edits[path] = json.dumps(lang, ensure_ascii=False, indent=2).encode()
    toml = 'META-INF/mods.toml'
    edits[toml] = old.read(toml).replace(b'version="1.7.1"', b'version="1.7.3-mobile"')
    assert b'version="1.7.3-mobile"' in edits[toml]
    for n in edits:
        if n.endswith('.json'): json.loads(edits[n])
    for n in ('WeatherMat', 'WeatherMat$Panel', 'MatRenderer', 'MobileLift','MobileLift$Air','MobileRender'):
        assert edits[classes+n+'.class'].startswith(b'\xca\xfe\xba\xbe')
    assert b'getGameTime' not in edits[classes+'MatRenderer.class'], 'Not reobfuscated!'
    assert b'StormField' in edits[classes+'MatRenderer.class']
    for name in ('sky_clouds','sky_up'):
        shader = assets+'shaders/core/'+name+'.fsh'
        assert edits[shader] != old.read(shader)
    recipe = json.loads(edits['data/tornadomod/recipes/weather_mat.json'])
    assert recipe['pattern'] == [' P ','PRP',' P ']
    assert recipe['result']['item'] == 'tornadomod:weather_mat'
    with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as jar:
        for n in old.namelist():
            if n not in edits: jar.writestr(n,old.read(n))
        for n, data in edits.items(): jar.writestr(n,data)
    with zipfile.ZipFile(out) as check:
        assert not check.testzip()
        assert len(set(check.namelist()))==len(check.namelist())
        for n in old.namelist():
            if n.endswith('.class') and n not in bindings: assert old.read(n)==check.read(n)
        print('Checked unaffected classes and',len(edits),'overlay entries.')
