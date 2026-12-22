"""Native WindSpigot + one protocol 47 client. Only isolated files and local MongoDB."""
import os,pathlib,shutil,subprocess,threading,socket,struct,time,zipfile
base=pathlib.Path(__file__).resolve().parents[1]
server=base/'target/test-server'
fixture=pathlib.Path('/home/nikita/apex-npc-pvp.tOJsqh/final-server')
if not server.exists():shutil.copytree(fixture,server)
assert server.is_relative_to(base/'target')
plugins=server/'plugins'
for name in ['ModesServerTest.jar','Alley.jar','ApexBuildModes.jar','ApexBuildWorlds.jar']:
 (plugins/name).unlink(missing_ok=True)
for source,name in [(base/'target/ApexDuels.jar','ApexDuels.jar'),(base/'target/CommandNPC-Fix.jar','CommandNPC-Fix.jar')]:
 shutil.copy2(source,plugins/name)
(plugins/'Alley/database/database.yml').write_text("mongo:\n  uri: 'mongodb://127.0.0.1:27109'\n  database: 'ApexSecurityValidation'\n")
p=plugins/'Alley/settings.yml';p.write_text(p.read_text().replace('auto-update: true','auto-update: false'))
(server/'ops.json').write_text('[]')
prop=(server/'server.properties').read_text()
import re
prop=re.sub(r'^server-port=.*','server-port=25589',prop,flags=re.M)
prop=re.sub(r'^server-ip=.*','server-ip=127.0.0.1',prop,flags=re.M)
prop=re.sub(r'^network-compression-threshold=.*','network-compression-threshold=-1',prop,flags=re.M)
(server/'server.properties').write_text(prop)
assert 'server-ip=127.0.0.1' in prop and '27109' in (plugins/'Alley/database/database.yml').read_text()
jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
classes=base/'target/probe-classes';classes.mkdir(exist_ok=True)
cp=':'.join(str(p) for p in [server/'server.jar',*plugins.glob('*.jar')])
subprocess.run([str(jdk/'javac'),'--release','8','-cp',cp,'-d',str(classes),str(base/'tests/SecurityProbe.java')],check=True)
with zipfile.ZipFile(plugins/'SecurityProbe.jar','w') as z:
 z.writestr('plugin.yml','name: SecurityProbe\nversion: test\nmain: SecurityProbe\ndepend: [Alley, CommandNPC, Citizens]\ncommands:\n  securityprobe: {}\n')
 for p in classes.rglob('*.class'):z.write(p,str(p.relative_to(classes)))
mongo=base/'target/mongo';mongo.mkdir(exist_ok=True)
db=subprocess.Popen(['/opt/apex-mc-test/mongod','--bind_ip','127.0.0.1','--port','27109','--dbpath',str(mongo),'--logpath',str(base/'target/mongo.log')],stdout=subprocess.DEVNULL,stderr=subprocess.STDOUT)
stop=threading.Event();chats=[];errors=[]
def vi(n):
 out=bytearray()
 while True:
  b=n&127;n>>=7;out.append(b|(128 if n else 0))
  if not n:return bytes(out)
def string(s):
 b=s.encode();return vi(len(b))+b
def readvi(s):
 out=0
 for i in range(5):
  b=s.recv(1)
  if not b:raise EOFError
  out|=(b[0]&127)<<(7*i)
  if b[0]<128:return out
 raise ValueError('varint')
def send(s,b):s.sendall(vi(len(b))+b)
def client():
 try:
  with socket.create_connection(('127.0.0.1',25589),timeout=10) as s:
   s.settimeout(1);send(s,b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25589)+vi(2));send(s,b'\x00'+string('SecurityGuest'));playing=False
   while not stop.is_set():
    try:n=readvi(s)
    except socket.timeout:continue
    data=b''
    while len(data)<n:
     part=s.recv(n-len(data))
     if not part:raise EOFError
     data+=part
    if not playing and data[0]==2:playing=True
    elif playing and data[0]==0:send(s,data)
    elif playing and data[0]==2:chats.append(data)
 except (EOFError,OSError) as e:
  if not stop.is_set():errors.append(str(e))
log=server/'security-console.log'
with log.open('w') as out:
 proc=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1500M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True)
 try:
  started=False
  for _ in range(240):
   time.sleep(.5);text=log.read_text(errors='replace')
   if 'SECURITY_FAIL' in text:raise RuntimeError('Security assertions failed: '+str(log))
   if not started and 'Done (' in text:
    started=True;threading.Thread(target=client,daemon=True).start()
   if 'SECURITY_PASS' in text:
    assert not any(b'Alley' in m or b'revere' in m or b'hmEmmy' in m for m in chats),'legacy brand in client chat'
    assert any(b'APEX' in m and b'DUELS' in m for m in chats),'missing APEX branding on wire'
    print(next(l for l in text.splitlines() if 'SECURITY_PASS' in l));break
   if proc.poll() is not None:raise RuntimeError('Server exited: '+str(log))
  else:raise TimeoutError('Test timeout: '+str(log))
 finally:
  stop.set()
  if proc.poll() is None:
   proc.stdin.write('stop\n');proc.stdin.flush()
   try:proc.wait(timeout=30)
   except subprocess.TimeoutExpired:proc.terminate();proc.wait(timeout=10)
  db.terminate();db.wait(timeout=30)
