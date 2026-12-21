"""Loopback-only WindSpigot tests using real protocol-47 TCP connections.
These stationary protocol clients test server velocity output, NOT human movement.
They deliberately do not model walking or KB; never interpret their Grim flags as false positives.
"""
from pathlib import Path
import subprocess,shutil,zipfile,socket,struct,threading,time,json,sys,statistics,re
repo=Path(__file__).resolve().parents[4];lab=repo/'ops/minecraft/knockback-lab';jdk=Path('/home/nikita/dev/tools/jdk/17/bin');server=lab/'target/server';server.mkdir(parents=True,exist_ok=True);plugins=server/'plugins';plugins.mkdir(exist_ok=True)
shutil.copy2(repo/'ops/minecraft/async-kb/target/server.jar',server/'server.jar')
shutil.copy2(lab/'profiles.yml',server/'knockback.yml')
classes=lab/'target/classes';classes.mkdir(parents=True,exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','17','-cp',str(server/'server.jar')+':'+str(server/'plugins/ProtocolLib.jar')+':'+str(server/'plugins/GrimAC.jar'),'-d',str(classes),str(lab/'tests/KnockbackProbe.java'),str(lab/'tests/GrimDebug.java'),str(lab/'src/ru/mcapex/kblab/ComboProfile.java')],check=True)
with zipfile.ZipFile(plugins/'KnockbackProbe.jar','w') as archive:
 archive.writestr('plugin.yml','name: KnockbackProbe\nversion: test\nmain: ru.mcapex.kblab.KnockbackProbe\ndepend: [ProtocolLib]\nsoftdepend: [GrimAC]\ncommands:\n  kbprobe: {}\n')
 for p in classes.rglob('*.class'):archive.write(p,str(p.relative_to(classes)))
port=25596
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text(f'server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nspawn-protection=0\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=4\nallow-flight=true\n')
# Keep every asynchronous combat option off; this test never contacts production.
(server/'windspigot.yml').write_text('config-version: 29\nsettings:\n  statistics: false\n  async:\n    knockback: false\n    entity-tracking:\n      enable: false\n  command:\n    version: false\n')
def vi(n):
 out=bytearray()
 while True:
  b=n&127;n>>=7;out.append(b|(128 if n else 0))
  if not n:return bytes(out)
def string(s):b=s.encode();return vi(len(b))+b
def rv(s):
 n=0
 for i in range(5):
  b=s.recv(1)
  if not b:raise EOFError()
  n|=(b[0]&127)<<(7*i)
  if b[0]<128:return n
 raise ValueError('varint')
def fromvi(b):
 n=0
 for i,v in enumerate(b):
  n|=(v&127)<<(7*i)
  if v<128:return n,i+1
class Client:
 def __init__(self,name):
  self.name=name;self.lock=threading.Lock();self.closed=False;self.playing=False;self.velocity=[];self.id=None;self.pose=None;self.seen=set()
  self.s=socket.create_connection(('127.0.0.1',port),timeout=10);self.s.settimeout(1)
  self.send(b'\x00'+vi(47)+string('localhost')+struct.pack('>H',port)+vi(2));self.send(b'\x00'+string(name))
  threading.Thread(target=self.read,daemon=True).start()
  if name=='KbLabA':threading.Thread(target=self.heartbeat,daemon=True).start()
 def send(self,b):
  with self.lock:self.s.sendall(vi(len(b))+b)
 def read(self):
  pose=[0.,0.,0.,0.,0.]
  try:
   while not self.closed:
    try:n=rv(self.s)
    except socket.timeout:continue
    body=b''
    while len(body)<n:
     more=self.s.recv(n-len(body))
     if not more:raise EOFError()
     body+=more
    packet,offset=fromvi(body);payload=body[offset:]
    if not self.playing and packet==2:self.playing=True
    elif self.playing and packet==1:
     self.id=struct.unpack('>i',payload[:4])[0];self.send(b'\x15'+string('en_US')+b'\x08\x00\x01\x7f')
    elif self.playing and packet==0x0c:self.seen.add(fromvi(payload)[0])
    elif self.playing and packet==0:self.send(body)
    elif self.playing and packet==0x32:self.send(b'\x0f'+payload[:-1]+b'\x01')
    elif self.playing and packet==8:
     coords=list(struct.unpack('>dddff',payload[:32]));flags=payload[32];pose=[coords[i]+pose[i] if flags&(1<<i) else coords[i] for i in range(5)]
     self.pose=tuple(pose);self.send(b'\x06'+struct.pack('>dddff?',*pose,True))
    elif self.playing and packet==0x12:
     entity,size=fromvi(payload)
     if entity==self.id:self.velocity.append(tuple(v/8000 for v in struct.unpack('>hhh',payload[size:size+6])))
  except (OSError,EOFError):pass
 def attack(self,target):
  body=b'\x02'+vi(target)+vi(1)
  with self.lock:self.s.sendall(b'\x01\x0a'+vi(len(body))+body)
 def heartbeat(self):
  ticks=0
  while not self.closed:
   time.sleep(.05)
   if self.playing:
    try:
     if self.pose and ticks%20==0:self.send(b'\x04'+struct.pack('>ddd?',*self.pose[:3],True))
     else:self.send(b'\x03\x01')
     ticks+=1
    except OSError:return
 def close(self):self.closed=True;self.s.close()
mode=sys.argv[1] if len(sys.argv)>1 else 'baseline';log=server/f'console-{mode}.log';f=log.open('w')
p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx768M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
clients=[];rows=[]
def cmd(text):p.stdin.write(text+'\n');p.stdin.flush()
def wait(needle,timeout=60):
 end=time.monotonic()+timeout
 while time.monotonic()<end:
  text=log.read_text(errors='replace')
  if p.poll() is not None or 'KB_LAB_FAIL' in text:raise RuntimeError(text[-3000:])
  if needle in text:return text
  time.sleep(.025)
 raise RuntimeError('timeout '+needle+' '+text[-1000:])
try:
 wait('Done (',120);clients=[Client('KbLabA'),Client('KbLabB')];wait('KbLabB[/',20);time.sleep(1)
 cmd('kbprobe setup');wait('KB_SETUP_READY');time.sleep(.4);seq=0
 for profile in (['tight'] if mode=='client' else ['current','vanilla','control','tight']):
  for scenario in (['standing'] if mode=='client' else ['standing','first','held','reset','falling','rising','opposing','moving_away','enchanted_held']):
   for repeat in range(1 if mode=='client' else 5):
    seq+=1;before=len(clients[1].velocity);cmd(f'kbprobe hit {profile} {scenario}');text=wait(f'KB_ROW {seq} ',10);time.sleep(.08)
    samples=[v for v in clients[1].velocity[before:] if abs(v[2])>.01]
    assert samples,('missing client velocity',profile,scenario)
    v=samples[-1];line=next(l for l in text.splitlines() if f'KB_ROW {seq} ' in l)
    assert 'damage=0.0' not in line,('missing damage',line)
    assert all(abs(n)<3 for n in v),('invalid velocity',v)
    rows.append({'profile':profile,'scenario':scenario,'velocity':v,'server':line.split('KB_ROW ',1)[1]})
 (lab/'target'/f'results-{mode}.json').write_text(json.dumps(rows,indent=2))
 print('CLIENT_ENTITY_IDS',[(c.name,c.id,sorted(c.seen)) for c in clients],flush=True)
 client_rows=[]
 for scenario in ['standing','first','held','reset']:
  seq+=1;cmd(f'kbprobe prepare tight {scenario}');wait(f'KB_READY {seq}',10);before=len(clients[1].velocity)
  if scenario in ['first','reset']:
   clients[0].send(b'\x0b'+vi(clients[0].id)+vi(4)+vi(0));clients[0].send(b'\x0b'+vi(clients[0].id)+vi(3)+vi(0))
  clients[0].attack(clients[1].id);wait(f'KB_CLIENT_DAMAGE {seq} cancelled=false',10);time.sleep(.12)
  samples=[v for v in clients[1].velocity[before:] if abs(v[2])>.01];assert samples,('no client-attack KB',scenario)
  client_rows.append({'scenario':scenario,'velocity':samples[-1]})
 if (plugins/'GrimAC.jar').exists():
  assert 'KB_GRIM_FLAG' not in log.read_text(errors='replace'),'protocol clients flagged before negative control'
  seq+=1;cmd('kbprobe prepare tight standing');wait(f'KB_READY {seq}',10);before=len(clients[1].velocity)
  clients[0].send(b'\x02'+vi(clients[1].id)+vi(1));wait('KB_GRIM_FLAG PacketOrderB',10);time.sleep(.12)
  assert not [v for v in clients[1].velocity[before:] if abs(v[2])>.01],'missing swing was accepted'
  print('KB_GRIM_NEGATIVE_CONTROL_PASS missing-animation attack blocked')
 print('KB_CLIENT_ATTACK_PASS',mode,client_rows)
 (lab/'target'/f'client-results-{mode}.json').write_text(json.dumps(client_rows,indent=2))
 print('KB_NATIVE_TEST_PASS',mode,'hits',len(rows))
 (lab/'target'/f'results-{mode}.json').write_text(json.dumps(rows,indent=2))
 for profile in (['tight'] if mode=='client' else ['current','vanilla','control','tight']):
  print(profile,{s:tuple(round(statistics.mean([r['velocity'][i] for r in rows if r['profile']==profile and r['scenario']==s]),4) for i in [1,2]) for s in (['standing'] if mode=='client' else ['standing','first','held','reset','falling','rising','opposing','moving_away','enchanted_held'])})
finally:
 for c in clients:c.close()
 if p.poll() is None:
  cmd('stop')
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
