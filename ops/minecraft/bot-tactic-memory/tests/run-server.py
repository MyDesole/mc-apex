import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,os,json,base64
base=pathlib.Path('/home/nikita/dev/apex');root=base/'ops/minecraft/bot-tactic-memory';jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
server=root/'target/test-server';server.mkdir(parents=True,exist_ok=True)
plugins=server/'plugins';plugins.mkdir(exist_ok=True)
shutil.copy2(base/'minecraft-tab-plugin/.deps/Spigot.jar',server/'server.jar')
subprocess.run(['bash',str(root/'build.sh')],check=True)
probe=root/'target/probe';probe.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',str(server/'server.jar')+':'+str(root/'target/ApexTierTests.jar'),'-d',str(probe),str(root/'tests/MovementExitBase.java'),str(root/'tests/MovementProbe.java'),str(root/'tests/MovementTest.java'),str(root/'tests/MemoryTest.java')]+[str(f) for f in (base/'ops/minecraft/bot-exit/tests/stubs').rglob('*.java')],check=True)
with zipfile.ZipFile(root/'target/ApexTierTests.jar') as src,zipfile.ZipFile(plugins/'ApexTierTests.jar','w') as dst:
 for entry in src.infolist():
  if entry.filename!='plugin.yml':dst.writestr(entry,src.read(entry.filename))
 dst.writestr('plugin.yml','name: ApexTierTests\nversion: test\nmain: ru.mcapex.tiertests.MovementProbe\ncommands:\n  exitprobe: {}\n')
 for file in probe.rglob('*.class'):dst.write(file,str(file.relative_to(probe)))
data=plugins/'ApexTierTests';data.mkdir(exist_ok=True)
(data/'bot-personas.yml').write_text('identities:\n  - name: SocialViewer\n    skin-uuid: 22222222-2222-2222-2222-222222222222\n  - name: FixtureSkin12345\n    skin-uuid: 11111111-1111-1111-1111-111111111111\n')
skin=plugins/'ApexSkins';skin.mkdir(exist_ok=True)
url='http://textures.minecraft.net/texture/'+'a'*64
(skin/'skins.json').write_text(json.dumps({'11111111-1111-1111-1111-111111111111':{'url':url,'model':'slim'}}))
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('allow-flight=true\nserver-ip=127.0.0.1\nserver-port=25595\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=10\n')
stop=threading.Event();packets={};errors=[]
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
  with socket.create_connection(('127.0.0.1',25595),timeout=10) as s:
   s.settimeout(1);send(s,b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25595)+vi(2));send(s,b'\x00'+string(name));playing=False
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
    elif playing and body[0] in (0x38,0x0c,0x02,0x17,0x18):packets.setdefault(name,[]).append(body)
 except (OSError,EOFError) as e:
  if not stop.is_set():errors.append((name,str(e)))
log=server/'test-console.log';f=log.open('w')
p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1000M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
def command(text):p.stdin.write(text+'\n');p.stdin.flush()
def await_log(needle,seconds=60):
 for _ in range(seconds*2):
  text=log.read_text(errors='replace')
  if ('BOT_EXIT_FAIL' in text or 'BOT_MOVEMENT_FAIL' in text) or p.poll() is not None:raise RuntimeError('Test failed: '+str(log))
  if needle in text:return
  time.sleep(.5)
 raise RuntimeError('Timeout '+needle)
try:
 await_log('Done (')
 for name in ['SocialViewer','SocialObserver']:threading.Thread(target=client,args=(name,),daemon=True).start()
 time.sleep(6);command('exitprobe');await_log('BOT_EXIT_PASS',30);time.sleep(1)
 assert not errors,errors
 assert 'BOT_MOVEMENT_NATIVE_PASS' in log.read_text(errors='replace')
 assert 'BOT_WEB_STRENGTH_PASS' in log.read_text(errors='replace')
 assert 'BOT_TACTIC_MEMORY_PASS' in log.read_text(errors='replace')
 assert 'BOT_KIT_PARITY_PASS' in log.read_text(errors='replace')
 assert sum(b[0]==0x17 for b in packets.get('SocialViewer',[]))>=12,'relative movement packets missing'
 assert sum(b[0]==0x18 for b in packets.get('SocialViewer',[]))>=1,'large teleport correction missing'
 subprocess.run([str(jdk/'java'),'-cp',str(probe)+':'+str(root/'target/ApexTierTests.jar')+':'+str(server/'server.jar'),'ru.mcapex.tiertests.MovementTest'],check=True)
 subprocess.run([str(jdk/'java'),'-cp',str(probe)+':'+str(root/'target/ApexTierTests.jar'),'ru.mcapex.tiertests.MemoryTest'],check=True)
 print('BOT_EXIT_PROTOCOL_PASS: /l, /leave, /hub, /lobby, /spawnhub, /bot leave, /bot exit return to lobby using actual callback')
finally:
 stop.set()
 if p.poll() is None:
  command('stop')
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
