import pathlib,fcntl,hashlib,shutil,subprocess,time,os,zipfile
root=pathlib.Path('/opt/minecraft/server');stage=pathlib.Path('/opt/minecraft/updates/pvp-features-20261213');lock=open('/opt/minecraft/ci/lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
jar=root/'plugins/ApexPvpTelemetry.jar';assert not jar.exists(),'Telemetry already installed'
with zipfile.ZipFile(stage/'ApexPvpTelemetry.jar') as archive:assert archive.testzip() is None
pids=subprocess.check_output(['pgrep','-f','^java .*WindSpigot-2.1.4.jar nogui$'],text=True).split();assert len(pids)==1
shutil.copy2(stage/'ApexPvpTelemetry.jar',jar.with_suffix('.jar.new'));os.replace(jar.with_suffix('.jar.new'),jar)
subprocess.run(['java','-cp',str(stage/'classes'),'ru.mcapex.diagnostics.AttachProbe',pids[0],str(stage/'enable.jar'),str(stage)],check=True)
for _ in range(50):
 if (stage/'enabled.txt').exists() or (stage/'error.txt').exists():break
 time.sleep(.2)
assert not (stage/'error.txt').exists(),(stage/'error.txt').read_text() if (stage/'error.txt').exists() else ''
proof=(stage/'enabled.txt').read_text();assert 'PVP_TELEMETRY_ENABLED_NO_RESTART' in proof;assert 'APEX|combat' in proof and 'APEX|match' in proof
print(proof,end='');print('LIVE_PID_UNCHANGED',pids[0]);print('PERSISTED_JAR_SHA256',hashlib.sha256(jar.read_bytes()).hexdigest())
