"""Run one prepared isolated test session with a silent-volume synthetic spectrum fixture."""
from pathlib import Path
import json, shutil, subprocess, wave, math, struct, sys, os
ROOT = Path(__file__).resolve().parents[1]
session = Path(sys.argv[1]).resolve()
assert session.is_relative_to(ROOT / 'runtime-test')
report = json.loads((session / 'preflight.json').read_text(encoding='utf-8'))
assert report['ready']
game = session / 'game'
prior = ROOT / 'runtime-test/smoke-12auuz21/game/saves'
for source in prior.iterdir():
    if source.is_dir():
        target = game / 'saves' / 'SpectrumTest'
        if not target.exists(): shutil.copytree(source, target)
        break
shutil.copy2(r'D:/.minecraft/versions/服务器用整合包1/mods/fabric-api-0.116.17+1.21.1.jar', game / 'mods' / 'fabric-api.jar')
config = game / 'config/starlight_player'
(config / 'music').mkdir(parents=True, exist_ok=True)
(config / 'settings.json').write_text(json.dumps({'volume':0,'autoHide':False,'settingsVersion':2,'hudOpacity':0.85,'corner':'BOTTOM_RIGHT'},indent=2),encoding='utf-8')
with wave.open(str(config / 'music/频谱测试.wav'),'wb') as sound:
    sound.setnchannels(2); sound.setsampwidth(2); sound.setframerate(22050)
    for second in range(35):
        data=bytearray()
        for i in range(22050):
            t=second+i/22050
            value=sum(math.sin(2*math.pi*f*t)*(0.5+0.5*math.sin(t*(k+1)*1.5)) for k,f in enumerate([110,440,1500,6000]))*.18
            sample=max(-32768,min(32767,int(value*30000)))
            data.extend(struct.pack('<hh',sample,sample))
        sound.writeframes(data)
(game / 'options.txt').write_text('onboardAccessibility:false\ntelemetryOptInExtra:false\nlang:zh_cn\nguiScale:2\npauseOnLostFocus:false\n',encoding='utf-8')
env=os.environ.copy()
for key in ['JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JDK_JAVA_OPTIONS','CLASSPATH']: env.pop(key,None)
env['TEMP']=env['TMP']=str(session/'tmp')
report['launched']=True
(session/'preflight.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print('Launching prepared test',session,flush=True)
with (session/'logs/console.log').open('wb') as output:
    result=subprocess.run(report['invocation'],cwd=game,env=env,stdout=output,stderr=subprocess.STDOUT)
print('exit',result.returncode)
raise SystemExit(result.returncode)
