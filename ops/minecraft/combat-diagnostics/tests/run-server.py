import os,pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,json,re
repo=pathlib.Path(__file__).resolve().parents[4]
root=repo/'ops/minecraft/combat-diagnostics'
jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
artifact=pathlib.Path('/home/nikita/combat-diagnostics')
def run(name,patched):
 server=artifact/name
 server.mkdir(exist_ok=True)
 plugins=server/'plugins';plugins.mkdir(exist_ok=True)
 shutil.copy2(artifact/('server-diagnostics.jar' if patched else 'server-base.jar'),server/'server.jar')
 if patched:
  shutil.copy2(root/'target/ApexCombatDiagnostics.jar',plugins/'ApexCombatDiagnostics.jar')
  shutil.copy2(repo/'ops/minecraft/pvp-audit/.deps/ProtocolLib.jar',plugins/'ProtocolLib.jar')
  if os.environ.get('DIAG_TEST_SPARK'):
   shutil.copy2(artifact/'spark.jar',plugins/'spark.jar')

 classes=artifact/'probe-classes';classes.mkdir(exist_ok=True)
 subprocess.run([str(jdk/'javac'),'--release','8','-cp',str(server/'server.jar'),'-d',str(classes),str(root/'tests/DiagnosticsProbe.java')],check=True)
 with zipfile.ZipFile(plugins/'DiagnosticsProbe.jar','w') as z:
  z.writestr('plugin.yml','name: DiagnosticsProbe\nversion: test\nmain: ru.mcapex.diagnosticstest.DiagnosticsProbe\ncommands:\n  diagprobe: {}\n')
  for p in classes.rglob('*.class'):z.write(p,str(p.relative_to(classes)))
 (server/'eula.txt').write_text('eula=true\n')
 (server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25590\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=6\n')
 log=server/'test-console.log';f=log.open('w')
 p=subprocess.Popen([str(jdk/'java'),'-Xverify:all','-Xms256M','-Xmx1000M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
 clients=[]
 results={}
 def cmd(text):p.stdin.write(text+'\n');p.stdin.flush();time.sleep(.1)
 def wait(needle,timeout=60):
  start=time.time()
  while time.time()-start<timeout:
   text=log.read_text(errors='replace')
   if p.poll() is not None or 'DIAG_TEST_FAIL' in text or 'VerifyError' in text:raise AssertionError(text[-2500:])
   if needle in text:return text
   time.sleep(.1)
  raise AssertionError('missing '+needle+' '+text[-1500:])
 try:
  wait('Done (',120)
  clients=[Client('AuditA'),Client('AuditB')];time.sleep(2)
  for scene in ['clear','spawn','window','cancel','zero','pvp','reach']:
   cmd('diagprobe setup '+scene)
   text=wait('DIAG_READY '+scene)
   line=next(l for l in text.splitlines() if 'DIAG_READY '+scene in l);target=int(line.split()[-1])
   time.sleep(.25)
   clients[0].send(b'\x02'+vi(target)+vi(1));time.sleep(.15)
   cmd('diagprobe report '+scene)
   text=wait('DIAG_RESULT '+scene)
   match=re.search(r'DIAG_RESULT '+scene+r' health=([0-9.]+)',text);results[scene]=float(match.group(1))
  cmd('diagprobe lag');wait('DIAG_LAG_COMPLETE')
  if patched:
   cmd('combatdiag mark test_results')
   cmd('combatdiag pause');cmd('diagprobe setup paused')
   text=wait('DIAG_READY paused');target=int(next(l for l in text.splitlines() if 'DIAG_READY paused' in l).split()[-1])
   clients[0].send(b'\x02'+vi(target)+vi(1));time.sleep(.25)
   cmd('diagprobe report paused');text=wait('DIAG_RESULT paused')
   results['paused']=float(re.search(r'DIAG_RESULT paused health=([0-9.]+)',text).group(1))
   cmd('combatdiag resume');cmd('combatdiag status');time.sleep(.5)
   if os.environ.get('DIAG_TEST_SPARK'):
    previous=set(server.rglob('*.sparkprofile'))
    cmd('combatdiag profile');time.sleep(2)
    cmd('combatdiag profile')
    wait('Профилировщик уже работает',10)
    cmd('diagprobe lag');wait('DIAG_LAG_COMPLETE')
    cmd('spark profiler stop --save-to-file')
    deadline=time.time()+20
    while time.time()<deadline and not (set(server.rglob('*.sparkprofile'))-previous):time.sleep(.2)
    assert set(server.rglob('*.sparkprofile'))-previous,'spark profile was not saved locally'
    print('SPARK_PROFILE_PASS local export, active manual profile preserved',flush=True)

 finally:
  for c in clients:c.close()
  if p.poll() is None:
   cmd('stop')
   try:p.wait(timeout=30)
   except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
  f.close()
 if patched:
  records=[]
  for file in sorted((plugins/'ApexCombatDiagnostics').glob('flight-*.jsonl')):
   records.extend(json.loads(line) for line in file.read_text().splitlines())
  records=[r for r in records if r['boot']==records[-1]['boot']]
  attacks=[r['attack'] for r in records if r['type']=='attack_context' and r['trigger']=='test_results']
  assert len(attacks)>=7,('missing attack contexts',len(attacks),records[-5:])
  outcomes={r['outcome'] for r in attacks}
  assert 'health_decreased' in outcomes,outcomes
  assert 'EntityPlayer:spawn_invulnerable' in outcomes,outcomes
  assert 'EntityLiving:no_damage_window' in outcomes,outcomes
  assert 'bukkit_damage_cancelled' in outcomes,outcomes
  assert 'EntityPlayer:pvp_or_team_rule' in outcomes,outcomes
  assert 'core_reach_or_visibility_gate' in outcomes or 'core_reach_gate' in outcomes,outcomes
  assert any(c['plugin']=='DiagnosticsProbe' and c['after']['cancelled'] for r in attacks for c in r['listener_changes']),attacks
  assert any(r['type']=='stall_stack' and any('Thread.sleep' in frame for frame in r['stack']) for r in records),'no stall stack'
  assert any(r['type']=='slow_tick' and r['work_ms']>=150 for r in records),'no true slow tick'
  assert any(r['outbound_decoded_position'] is not None for r in attacks),'no outbound entity positions'
  assert any(r['type']=='velocity_packet' for r in records) or any(r['victim_after']['velocity_changed'] for r in attacks),'no velocity evidence'
  print('DIAGNOSTICS_TRACE_PASS',sorted(outcomes),flush=True)
 return results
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

baseline=run('baseline',False)
instrumented=run('instrumented',True)
assert {k:v for k,v in instrumented.items() if k!='paused'}==baseline,(baseline,instrumented)
assert instrumented['paused']==baseline['clear'],(baseline,instrumented)
assert baseline['clear']<20 and baseline['cancel']==20 and baseline['spawn']==20 and baseline['window']==20,baseline
print('DIAGNOSTICS_TRANSPARENCY_PASS',json.dumps({'baseline':baseline,'instrumented':instrumented}),flush=True)
