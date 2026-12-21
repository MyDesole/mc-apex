"""Reproduces stale manager on the installed class, then verifies the patch with real TAB reloads."""
import pathlib,subprocess,shutil,zipfile,time
root=pathlib.Path(__file__).resolve().parents[1];repo=root.parents[2];jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
classes=root/'target/tabguard-fixture';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','8','-cp',str(repo/'minecraft-tab-plugin/.deps/Spigot.jar'),'-d',str(classes),*[str(p) for p in (root/'tests/tabguard').rglob('*.java')]],check=True)
def run(patched):
 server=root/('target/tabguard-fixed-server' if patched else 'target/tabguard-old-server');server.mkdir(exist_ok=True)
 plugins=server/'plugins';plugins.mkdir(exist_ok=True)
 shutil.copy2(repo/'minecraft-tab-plugin/.deps/Spigot.jar',server/'server.jar');shutil.copy2(repo/'minecraft-tab-plugin/.deps/TAB.jar',plugins/'TAB.jar')
 with zipfile.ZipFile(plugins/'ApexTierTests.jar','w') as dest:
  dest.writestr('plugin.yml','name: ApexTierTests\nversion: test\nmain: ru.mcapex.tiertests.ApexTierTests\ndepend: [TAB]\ncommands:\n  tabguardtest: {}\n')
  for p in classes.rglob('*.class'):dest.write(p,str(p.relative_to(classes)))
  with zipfile.ZipFile(root/('target/ApexTierTests-tabguard.jar' if patched else '.deps/ApexTierTests-before-tabguard.jar')) as source:
   for name in source.namelist():
    if name.startswith('ru/mcapex/tiertests/TabGuard'):dest.writestr(name,source.read(name))
 (server/'eula.txt').write_text('eula=true\n');(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25589\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\n')
 log=server/'console.log';out=log.open('w');p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1200M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True)
 def wait(text,timeout=100):
  start=time.time()
  while time.time()-start<timeout:
   content=log.read_text(errors='replace')
   if text in content:return
   if p.poll() is not None:raise AssertionError(content[-1500:])
   time.sleep(.1)
  raise AssertionError('missing '+text+' '+content[-1500:])
 def cmd(text):p.stdin.write(text+'\n');p.stdin.flush()
 try:
  wait('Done (');cmd('tabguardtest initial');wait('TABGUARD_PASS initial')
  cmd('tab reload');wait('Successfully reloaded');cmd('tabguardtest reloaded')
  wait('TABGUARD_PASS reloaded' if patched else 'TABGUARD_FAIL')
  content=log.read_text(errors='replace')
  if patched:assert 'TABGUARD_FAIL' not in content
  else:assert 'disabled manager reused after TAB reload' in content
 finally:
  if p.poll() is None:
   cmd('stop')
   try:p.wait(timeout=30)
   except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
  out.close()
run(False);run(True)
print('TABGUARD_REGRESSION_PASS: old installed class reproduces stale manager; patched class rebinds real TAB and resets only stale paused state')
