"""Isolated WindSpigot 1.8 + production TAB/LP; no production data or accounts."""
import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,os
root=pathlib.Path('/home/nikita/dev/apex/minecraft-tab-plugin')
style=pathlib.Path('/home/nikita/dev/apex/ops/minecraft/ui-style')
jdk=pathlib.Path(os.environ.get('JAVA_HOME','/home/nikita/dev/tools/jdk/17'))/'bin'
server=style/'target/test-server';server.mkdir(parents=True,exist_ok=True)
plugins=server/'plugins';plugins.mkdir(exist_ok=True)
for src,dst in [(root/'.deps/Spigot.jar',server/'server.jar'),(root/'.deps/TAB.jar',plugins/'TAB.jar'),(root/'.deps/LuckPerms.jar',plugins/'LuckPerms.jar'),(root/'target/ApexTab.jar',plugins/'ApexTab.jar')]:shutil.copy2(src,dst)
(plugins/'TAB').mkdir(exist_ok=True)
for name in ['config.yml','groups.yml']:shutil.copy2(root/'config'/name,plugins/'TAB'/name)
classes=root/'target/test-stub';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',':'.join(str(p) for p in (root/'.deps').glob('*.jar')),'-d',str(classes),str(root/'src/test/support/ApexTierTests.java')],check=True)
with zipfile.ZipFile(plugins/'ApexTierTests.jar','w') as jar:
 jar.writestr('plugin.yml','name: ApexTierTests\nversion: test\nmain: ru.mcapex.tiertests.ApexTierTests\ndepend: [LuckPerms, TAB]\ncommands:\n  tabcheck: {}\n')
 for p in classes.rglob('*.class'):jar.write(p,str(p.relative_to(classes)))
probeclasses=style/'target/probe-classes';probeclasses.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',str(root/'.deps/Spigot.jar')+':'+str(style/'target/classes'),'-d',str(probeclasses),str(style/'tests/UiProbe.java')],check=True)
with zipfile.ZipFile(plugins/'UiProbe.jar','w') as z:
 z.writestr('plugin.yml','name: UiProbe\nversion: test\nmain: ru.mcapex.tiertests.UiProbe\ncommands:\n  uiprobe: {}\n')
 for folder in [probeclasses,style/'target/classes']:
  for file in folder.rglob('*.class'):
   if folder==probeclasses or file.name.startswith(('UiStyle','FbHud')):z.write(file,str(file.relative_to(folder)))
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25587\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=100\n')
stop=threading.Event(); packets={};errors=[]
def vi(n):
 out=bytearray()
 while True:
  b=n&127;n>>=7;out.append(b|(128 if n else 0))
  if not n:return bytes(out)
def string(v):b=v.encode();return vi(len(b))+b
def readvi(s):
 out=0
 for i in range(5):
  b=s.recv(1)
  if not b:raise EOFError()
  out|=(b[0]&127)<<(7*i)
  if b[0]<128:return out
 raise ValueError('varint')
def send(s,body):s.sendall(vi(len(body))+body)
def client(name):
 try:
  with socket.create_connection(('127.0.0.1',25587),timeout=10) as s:
   s.settimeout(1);send(s,b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25587)+vi(2));send(s,b'\x00'+string(name));playing=False
   while not stop.is_set():
    try:length=readvi(s)
    except socket.timeout:continue
    body=b''
    while len(body)<length:
     chunk=s.recv(length-len(body))
     if not chunk:raise EOFError()
     body+=chunk
    if not playing and body[0]==2:playing=True
    elif playing and body[0]==0:send(s,body)
    elif playing and body[0] in (0x38,0x47,0x3b,0x3c,0x3d,0x3e):packets.setdefault(name,[]).append(body)
 except (OSError,EOFError) as e:
  if not stop.is_set():errors.append((name,str(e)))
log=server/'test-console.log'
f=log.open('w');p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1200M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
def command(text):p.stdin.write(text+'\n');p.stdin.flush()
def await_log(needle,seconds=75):
 for _ in range(seconds*2):
  text=log.read_text(errors='replace')
  if 'UI_PROTOCOL_FAIL' in text or 'TAB_SERVER_FAIL' in text or p.poll() is not None:raise RuntimeError('Test server failed; '+str(log))
  if needle in text:return
  time.sleep(.5)
 raise RuntimeError('Timeout waiting for '+needle+'; '+str(log))
try:
 await_log('Done (',120)
 command('tab reload');time.sleep(2)
 for name in ['TabHigh','TabLow','TabVip','TabAdmin']:threading.Thread(target=client,args=(name,),daemon=True).start()
 time.sleep(8);command('apextab');command('tab parse TabHigh %apextab_clan%');time.sleep(1);command('tabcheck');await_log('TAB_SERVER_PASS initial')
 command('tab reload');time.sleep(4);command('tabcheck change');time.sleep(3);command('tabcheck');await_log('TAB_SERVER_PASS changed')
 command('uiprobe');await_log('UI_PROTOCOL_PASS');time.sleep(1)
 assert 'UI_PROTOCOL_FAIL' not in log.read_text(errors='replace')
 assert not errors,errors
 assert len(packets)==4,packets.keys()
 for name,data in packets.items():
  assert any(b'APX' in packet for packet in data),name+' missing rendered clan in packets'
  assert any(b'NEW' in packet for packet in data),name+' missing live clan update'
  assert any('ᴠɪᴘ'.encode() in packet for packet in data),name+' missing rendered rank in packets'
  assert any(b'mc-apex.ru' in packet for packet in data),name+' missing original header/footer packet'
  assert any(b'"bold":true' in packet or '§l'.encode() in packet or b'\\u00a7l' in packet for packet in data),name+' missing bold style in outgoing packets'
 text=log.read_text(errors='replace')
 assert 'Error occurred while enabling ApexTab' not in text
 print('TAB_SERVER_PASS: ordinary TAB, site-coloured clan, bold rank, tier suffix, live refresh, reload')
finally:
 stop.set()
 if p.poll() is None:
  command('stop')
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
