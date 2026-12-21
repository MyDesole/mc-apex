"""Disposable WindSpigot 1.8: /report command, GUI, alerts and HTTP failure paths."""
import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time
root=pathlib.Path(__file__).resolve().parents[1];jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
server=root/'target/test-server';server.mkdir(parents=True,exist_ok=True);plugins=server/'plugins';plugins.mkdir(exist_ok=True)
deps=root.parent/'minecraft-tab-plugin/.deps'
for src,dst in [(deps/'Spigot.jar',server/'server.jar'),(deps/'LuckPerms.jar',plugins/'LuckPerms.jar'),(root/'target/ApexReports.jar',plugins/'ApexReports.jar')]:shutil.copy2(src,dst)
classes=root/'target/test-support';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-encoding','UTF-8','-cp',str(deps/'Spigot.jar'),'-d',str(classes),*[str(p) for p in (root/'tests/support').glob('*.java')]],check=True)
for name in ['ApexAuth','ApexTierTests']:
 with zipfile.ZipFile(plugins/(name+'.jar'),'w') as z:
  z.writestr('plugin.yml','name: '+name+'\nversion: test\nmain: ru.mcapex.reporttests.'+name+'\n'+('commands:\n  reportcheck: {}\n' if name=='ApexTierTests' else ''))
  for p in (classes/'ru/mcapex/reporttests').glob(name+'*.class'):z.write(p,str(p.relative_to(classes)))
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25591\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=20\n')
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
  self.name=name;self.s=socket.create_connection(('127.0.0.1',25591),timeout=10);self.s.settimeout(1);self.messages=[];self.windows=[];self.closed=False;self.playing=False;self.lock=threading.Lock()
  self.send(b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25591)+vi(2));self.send(b'\x00'+string(name))
  threading.Thread(target=self.read,daemon=True).start()
 def send(self,b):
  with self.lock:self.s.sendall(vi(len(b))+b)
 def chat(self,value):self.send(b'\x01'+string(value))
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
    elif self.playing and body[0]==2:self.messages.append(body.decode(errors='replace'))
    elif self.playing and body[0]==0x2d:self.windows.append(body[1])
  except (OSError,EOFError):pass
 def wait(self,word,timeout=10):
  start=time.time()
  while time.time()-start<timeout:
   if any(word in m for m in self.messages):return
   time.sleep(.05)
  raise AssertionError(self.name+': missing '+word)
 def close(self):self.closed=True;self.s.close()
log=server/'test-console.log';f=log.open('w');p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1200M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
clients=[]
def cmd(text):p.stdin.write(text+'\n');p.stdin.flush()
def reset(mode=''):
 cmd('reportcheck reset '+mode);time.sleep(.2)
try:
 for _ in range(240):
  text=log.read_text(errors='replace')
  if p.poll() is not None:raise AssertionError('Server exited')
  if 'Done (' in text:break
  time.sleep(.5)
 else:raise AssertionError('Startup timeout')
 for name in ['ReportReader','ReportTarget','ReportStaff','ReportPending']:clients.append(Client(name))
 reader,target,staff,pending=clients;time.sleep(3)
 pending.chat('/report ReportTarget reach');pending.wait('Сначала войди')
 reader.chat('/report ReportReader reach');reader.wait('Нельзя пожаловаться на себя')
 reader.chat('/report MissingName reach');reader.wait('недоступен')
 reader.chat('/report ReportTarget');
 for _ in range(100):
  if reader.windows:break
  time.sleep(.05)
 assert reader.windows,'GUI did not open'
 reader.send(b'\x0e'+struct.pack('>Bhbhbh',reader.windows[-1],12,0,1,0,-1))
 reader.wait('Жалоба #42 отправлена');staff.wait('REPORT #42');time.sleep(.2)
 assert not any('REPORT #42' in m for m in target.messages),'target sees staff report'
 assert not any('REPORT #42' in m for m in pending.messages),'pending user sees report'
 cmd('reportcheck 1');time.sleep(.2)
 reader.chat('/report ReportTarget fly');reader.wait('Следующая жалоба')
 alert_count=sum('REPORT #42' in m for m in staff.messages)
 reset('duplicate');reader.chat('/report ReportTarget reach');reader.wait('уже ожидает рассмотрения');time.sleep(.2)
 assert sum('REPORT #42' in m for m in staff.messages)==alert_count,'duplicate repeated alerts'
 cmd('reportcheck 2');time.sleep(.2)
 reset('fail');reader.chat('/report ReportTarget cheating');reader.wait('Не удалось отправить жалобу')
 assert sum('REPORT #42' in m for m in staff.messages)==alert_count,'failure alerted staff as success'
 cmd('reportcheck 2');time.sleep(.2)
 reset();reader.chat('/report ReportTarget Подозрительно летает');
 for _ in range(100):
  if sum('Жалоба #42 отправлена' in m for m in reader.messages)==2:break
  time.sleep(.05)
 assert sum('Жалоба #42 отправлена' in m for m in reader.messages)==2,'custom reason not accepted'
 cmd('reportcheck 3');time.sleep(.3)
 text=log.read_text(errors='replace')
 assert 'REPORT_CHECK_FAIL' not in text and 'REPORT_CHECK_PASS 3' in text,text[-2500:]
 assert 'Error occurred while enabling ApexReports' not in text
 print('REPORT_SERVER_PASS: four clients, command and GUI, self/offline/auth checks, cooldown, staff-only alerts, idempotent response, API failure, custom reason')
finally:
 for c in clients:c.close()
 if p.poll() is None:
  cmd('stop')
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close()
