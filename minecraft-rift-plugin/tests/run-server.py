"""Real WindSpigot 1.8.8 and eight protocol-47 clients, isolated from production."""
import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,os
root=pathlib.Path(__file__).resolve().parents[1]
base=root.parent;jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
server=root/'target/test-server';server.mkdir(parents=True,exist_ok=True)
plugins=server/'plugins';plugins.mkdir(exist_ok=True)
shutil.copy2(base/'minecraft-tab-plugin/.deps/Spigot.jar',server/'server.jar')
subprocess.run(['bash',str(root/'build.sh')],check=True)
probe=root/'target/harness';probe.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',str(server/'server.jar')+':'+str(root/'target/ApexRift.jar'),'-d',str(probe),str(root/'tests/RiftHarness.java')],check=True)
with zipfile.ZipFile(base/'ops/minecraft/rift-bush-visibility/target/ApexTierTests.jar') as gatejar:
 for entry in gatejar.namelist():
  if entry.startswith('ru/mcapex/tiertests/AlleyGate') and entry.endswith('.class'):
   file=probe/entry;file.parent.mkdir(parents=True,exist_ok=True);file.write_bytes(gatejar.read(entry))
with zipfile.ZipFile(root/'target/ApexRift.jar') as src,zipfile.ZipFile(plugins/'ApexRift.jar','w') as dst:
 for entry in src.infolist():
  if entry.filename!='plugin.yml':dst.writestr(entry,src.read(entry.filename))
 dst.writestr('plugin.yml','name: ApexRift\nversion: test\nmain: ru.mcapex.rift.RiftHarness\ncommands:\n  rift:\n    aliases: [gemrush, gr]\n  riftprobe: {}\npermissions:\n  apexrift.admin:\n    default: op\n')
 for file in probe.rglob('*.class'):dst.write(file,str(file.relative_to(probe)))
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25591\nonline-mode=false\nallow-flight=true\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=20\n')
stop=threading.Event();packets={};errors=[];connections={};send_locks={}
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
def send(s,body):
 with send_locks.setdefault(s,threading.Lock()):s.sendall(vi(len(body))+body)
def tick_client(s):
 while not stop.is_set():
  time.sleep(.05)
  try:send(s,b'\x03\x01')
  except OSError:return
def client(name):
 try:
  with socket.create_connection(('127.0.0.1',25591),timeout=10) as s:
   s.settimeout(1);connections[name]=s;send(s,b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25591)+vi(2));send(s,b'\x00'+string(name));playing=False;pose=[0.,0.,0.,0.,0.]
   while not stop.is_set():
    try:length=readvi(s)
    except socket.timeout:continue
    body=b''
    while len(body)<length:
     chunk=s.recv(length-len(body))
     if not chunk:raise EOFError()
     body+=chunk
    if not playing and body[0]==2:
     playing=True;threading.Thread(target=tick_client,args=(s,),daemon=True).start()
    elif playing and body[0]==0:send(s,body)
    elif playing and body[0]==0x08:
     coords=list(struct.unpack('>dddff',body[1:33]));flags=body[33]
     pose=[coords[i]+pose[i] if flags&(1<<i) else coords[i] for i in range(5)]
     send(s,b'\x06'+struct.pack('>dddff',*pose)+b'\x01')
    elif playing and body[0] in (0x0f,0x02,0x45,0x3b,0x3c,0x3d,0x3e,0x2f,0x1f,0x09,0x0e,0x1c,0x0f,0x13,0x29,0x12):packets.setdefault(name,[]).append(body)
 except (OSError,EOFError) as e:
  if not stop.is_set():errors.append((name,str(e)))
log=server/'test-console.log';f=log.open('w')
p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1500M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
def command(text):p.stdin.write(text+'\n');p.stdin.flush()
def await_log(needle,seconds=75):
 for _ in range(seconds*2):
  text=log.read_text(errors='replace')
  if 'RIFT_NATIVE_FAIL' in text or 'Could not pass event' in text or 'Task #' in text and 'generated an exception' in text or p.poll() is not None:raise RuntimeError('Test failed: '+str(log))
  if needle in text:return
  time.sleep(.5)
 raise RuntimeError('Timeout '+needle)
try:
 await_log('Done (',120)
 for i in range(8):threading.Thread(target=client,args=('RiftP'+str(i),),daemon=True).start()
 time.sleep(6);command('riftprobe bow' if os.environ.get('RIFT_BOW_ONLY') else 'riftprobe');await_log('RIFT_BOW_INPUT_READY',100)
 time.sleep(.1)
 held=next(b[4:] for b in reversed(packets['RiftP0']) if b[0]==0x2f and b[1]==0 and struct.unpack('>h',b[2:4])[0]==36 and struct.unpack('>h',b[4:6])[0]==261)
 send(connections['RiftP0'],b'\x08'+struct.pack('>q',-1)+b'\xff'+held+b'\x00\x00\x00')
 await_log('BOW_TRACE using=true',10)
 time.sleep(.8)
 send(connections['RiftP0'],b'\x07'+vi(5)+struct.pack('>q',0)+b'\x00')
 await_log('RIFT_BOW_SHOT 1',10)
 for shot in [2,3]:
  send(connections['RiftP0'],b'\x08'+struct.pack('>q',-1)+b'\xff'+held+b'\x00\x00\x00')
  time.sleep(.65)
  send(connections['RiftP0'],b'\x07'+vi(5)+struct.pack('>q',0)+b'\x00')
  await_log('RIFT_BOW_SHOT '+str(shot),10)
 await_log('RIFT_BOW_INPUT_PASS',10)
 await_log('RIFT_INPUT_READY',10)
 send(connections['RiftP0'],b'\x09'+struct.pack('>h',8))
 send(connections['RiftP0'],b'\x07'+vi(4)+struct.pack('>q',0)+b'\x00')
 await_log('RIFT_INPUT_OUTSIDE',10)
 send(connections['RiftP0'],b'\x09'+struct.pack('>h',5))
 send(connections['RiftP0'],b'\x07'+vi(4)+struct.pack('>q',0)+b'\x00')
 await_log('RIFT_INPUT_PASS',10);time.sleep(1)
 assert not errors,errors
 for name in ["RiftP"+str(i) for i in range(6)]:
  assert any(b[0]==0x45 for b in packets[name]),'missing titles '+name
  assert any(b'APEX' in b for b in packets[name]),'missing native sidebar '+name
 xp=[]
 for body in packets['RiftP0']:
  if body[0]==0x1f:
   level=0
   for i,b in enumerate(body[5:]):
    level|=(b&127)<<(7*i)
    if b<128:break
   xp.append(level)
 assert 0 in xp and 66 in xp and 93 not in xp,('XP must be neutral during match, normal outside',xp)
 assert any(b==b'\x09\x00' for b in packets['RiftP0']),'missing locked held-slot update'
 fireballs=0
 for body in packets['RiftP0']:
  if body[0]==0x0e:
   offset=1
   while body[offset]&128:offset+=1
   offset+=1
   if body[offset]==63:fireballs+=1
 assert fireballs>=3,('missing vanilla large-fireball spawn packets',fireballs)
 tnt=0
 for body in packets['RiftP0']:
  if body[0]==0x0e:
   offset=1
   while body[offset]&128:offset+=1
   offset+=1
   if body[offset]==50:tnt+=1
 assert tnt>=4,('missing TNT model packets',tnt)
 for marker in ['RIFT_ROLES_PASS','RIFT_FLOW_PASS','RIFT_BUILD_PASS','RIFT_NEW_KITS_PASS','RIFT_PHANTOM_PASS','RIFT_TEAMS_PASS','RIFT_TACTICS_PASS','RIFT_BAT_SWARM_PASS']:
  assert marker in log.read_text(errors='replace'),marker
 bats=0
 for body in packets['RiftP0']:
  if body[0]==0x0f:
   offset=1
   while body[offset]&128:offset+=1
   offset+=1
   if body[offset]==65:bats+=1
 assert bats>=12,('missing native bat spawn packets',bats)
 pearls=0
 for body in packets['RiftP0']:
  if body[0]==0x0e:
   offset=1
   while body[offset]&128:offset+=1
   offset+=1
   if body[offset]==65:pearls+=1
 assert pearls>=2,('missing visible ender pearl packets',pearls)
 arrows=0
 for body in packets['RiftP0']:
  if body[0]==0x0e:
   offset=1
   while body[offset]&128:offset+=1
   offset+=1
   if body[offset]==60:arrows+=1
 assert arrows>=4,('missing actual arrow model packets',arrows)
 living_types=[]
 for body in packets['RiftP0']:
  if body[0]==0x0f:
   offset=1
   while body[offset]&128:offset+=1
   living_types.append(body[offset+1])
 assert living_types.count(65)>=12 and 99 in living_types,('missing actual bat/golem wire types',living_types)
 assert 0 not in living_types,'unregistered living entity would be invisible or invalid on a real client'
 # Private armor-stand label packets, crosshair confirmation and actual healing.
 assert any(b[0] in (0x0f,0x1c) and '❤'.encode() in b for b in packets['RiftP4']),'missing ally health packets'
 assert any(b[0] in (0x0f,0x1c) and '◆ 5'.encode() in b for b in packets['RiftP1']),'missing carrier count'
 assert any(b[0]==0x45 and '✕'.encode() in b for b in packets['RiftP0']),'missing hit marker'
 assert any(b[0]==0x45 and '✦'.encode() in b for b in packets['RiftP0']),'missing kill confirmation'
 assert any(b[0]==0x45 and b'+1.5' in b for b in packets['RiftP4']),'missing effective healing feedback'
 import re
 text=log.read_text(errors='replace')
 hidden_id=int(re.search(r'RIFT_LABEL_HIDDEN id=(\d+)',text).group(1))
 shown_id=int(re.search(r'RIFT_LABEL_REVEALED id=(\d+)',text).group(1))
 def read_var(data,offset):
  value=0
  for i in range(5):
   b=data[offset];offset+=1;value|=(b&127)<<(7*i)
   if b<128:return value,offset
  raise ValueError('varint')
 destroyed=[]
 for body in packets['RiftP1']:
  if body[0]==0x13:
   count,offset=read_var(body,1)
   for _ in range(count):
    entity,offset=read_var(body,offset);destroyed.append(entity)
 assert hidden_id in destroyed,'hidden carrier label not removed on client'
 assert any(body[0]==0x0f and read_var(body,1)[0]==shown_id for body in packets['RiftP1']),'revealed label not spawned on client'
 assert 'RIFT_FEEDBACK_PASS' in text
 assert any(b[0]==0x45 and 'ЛКМ'.encode() in b for b in packets['RiftP0']),'missing centered basic attack cooldown'
 assert sum(1 for b in packets['RiftP0'] if b[0]==0x2f and b[1]==0 and b[2:4]==struct.pack('>h',9) and b[4:6]==struct.pack('>h',262) and b[6]==64)>=3,'missing client ammo correction after repeated shots'
 assert any(b[0]==0x12 for b in packets['RiftP0']),'missing actual knockback packets'
 assert any(b[0] in (0x0f,0x1c) and 'До конца:'.encode() in b for b in packets['RiftP0']),'missing boss bar timer packets'
 print('RIFT_FEEDBACK_PROTOCOL_PASS: health and carrier labels, crosshair/kill cues, real healing amount, hidden-label removal, reveal and cleanup')
 print('RIFT_NEW_FEATURES_PROTOCOL_PASS: mandatory class after queue selection; arrow models and destructible cover verified')
 print('RIFT_EXPANSION_PROTOCOL_PASS: healer, glider, builder, bomber, official 2v2, warmup/cages/results flight and admin building')
 print('RIFT_VISUAL_PROTOCOL_PASS: real large fireball objects sent to client, full Phantom invisibility, flying teleport pearl, wall collision and cleanup')
 print('RIFT_INPUT_PROTOCOL_PASS: native Q, slot scroll, unchanged weapon, stable zero XP, normal controls after exit')
 print('RIFT_PROTOCOL_PASS: eight clients played the 4v4 scenario; match titles, HUD and results verified')
finally:
 stop.set()
 if p.poll() is None:
  command('stop')
  try:p.wait(timeout=45)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
