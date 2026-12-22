import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,json
root=pathlib.Path(__file__).resolve().parents[1];repo=root.parents[2];jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
server=root/'target/test-server';server.mkdir(parents=True,exist_ok=True);plugins=server/'plugins';plugins.mkdir(exist_ok=True)
for src,dst in [(repo/'minecraft-tab-plugin/.deps/Spigot.jar',server/'server.jar'),(root/'.deps/ProtocolLib.jar',plugins/'ProtocolLib.jar'),(root/'target/ApexPvpAudit.jar',plugins/'ApexPvpAudit.jar')]:shutil.copy2(src,dst)
classes=root/'target/test-support';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','17','-cp',str(server/'server.jar'),'-d',str(classes),str(root/'tests/AuditProbe.java')],check=True)
with zipfile.ZipFile(plugins/'AuditProbe.jar','w') as z:
 z.writestr('plugin.yml','name: AuditProbe\nversion: test\nmain: ru.mcapex.pvptest.AuditProbe\ndepend: [ApexPvpAudit]\ncommands:\n  auditprobe: {}\n')
 for p in classes.rglob('*.class'):z.write(p,str(p.relative_to(classes)))
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25590\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=20\n')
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
class Client:
 def __init__(self,name):
  self.s=socket.create_connection(('127.0.0.1',25590),timeout=10);self.s.settimeout(1);self.closed=False;self.playing=False;self.lock=threading.Lock()
  self.send(b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25590)+vi(2));self.send(b'\x00'+string(name))
  threading.Thread(target=self.read,daemon=True).start()
 def send(self,b):
  with self.lock:self.s.sendall(vi(len(b))+b)
 def read(self):
  try:
   while not self.closed:
    try:n=readvi(self.s)
    except socket.timeout:continue
    body=b''
    while len(body)<n:
     chunk=self.s.recv(n-len(body))
     if not chunk:raise EOFError()
     body+=chunk
    if not self.playing and body[0]==2:self.playing=True
    elif self.playing and body[0]==0:self.send(body)
    elif self.playing and body[0]==8:
     pos=struct.unpack('>dddffB',body[1:34]);self.send(b'\x06'+struct.pack('>dddff?',*pos[:5],True))
  except (OSError,EOFError):pass
 def close(self):self.closed=True;self.s.close()
log=server/'test-console.log';f=log.open('w');p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1200M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
clients=[]
def cmd(text):p.stdin.write(text+'\n');p.stdin.flush();time.sleep(.25)
def wait(needle,timeout=60):
 start=time.time()
 while time.time()-start<timeout:
  text=log.read_text(errors='replace')
  if p.poll() is not None or 'AUDIT_TEST_FAIL' in text:raise AssertionError(text[-2000:])
  if needle in text:return text
  time.sleep(.1)
 raise AssertionError('missing '+needle+' '+text[-1500:])
try:
 wait('Done (',120)
 clients=[Client('AuditA'),Client('AuditB')];time.sleep(2)
 cmd('auditprobe setup');text=wait('AUDIT_SETUP')
 line=next(l for l in text.splitlines() if 'AUDIT_SETUP' in l);target=int(line.split()[-1])
 time.sleep(4);cmd('pvpaudit start AuditA AuditB 60');wait('PVP_AUDIT_STARTED')
 clients[0].send(b'\x02'+vi(target)+vi(1));time.sleep(.5)
 cmd('auditprobe hit');cmd('auditprobe cancel');cmd('auditprobe hit');cmd('auditprobe lag');time.sleep(1)
 cmd('pvpaudit stop');wait('PVP_AUDIT_STOPPED');cmd('auditprobe verify');wait('AUDIT_RESTORE_PASS')
 files=sorted((plugins/'ApexPvpAudit').glob('audit-*.jsonl'));assert files
 rows=[json.loads(line) for line in files[-1].read_text().splitlines()]
 assert any(r['type']=='attack_packet' for r in rows),'missing attack packet'
 assert any(r['type']=='damage_final' and r['cancelled'] for r in rows),'missing cancelled event'
 assert any(r['type']=='listener_change' and r['plugin']=='AuditProbe' and r['cancelled_after'] for r in rows),'missing cancellation attribution'
 assert any(r['type']=='damage_final' and not r['cancelled'] for r in rows),'missing allowed damage'
 assert any(r['type']=='slow_tick_gap' for r in rows),'missing slow tick gap'
 initial={r['event']: r for r in rows if r['type']=='damage_initial'}
 results=[r for r in rows if r['type']=='damage_final']
 assert all(r['event'] in initial for r in results),'missing pre-listener damage sample'
 assert all(r['held_item'] and 0 <= r['held_slot'] <= 8 and r['attack_attribute'] >= 0 for r in initial.values()),'missing attacker equipment'
 assert rows[-1]['type']=='summary'
 print('PVP_AUDIT_TEST_PASS: native attack packet, allowed/cancelled damage, exact cancelling plugin, tick gap, bounded file, listener order restored')
finally:
 for c in clients:c.close()
 if p.poll() is None:
  cmd('stop')
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
