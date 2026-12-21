"""Install tested command hardening with backups and a graceful service restart."""
import datetime,fcntl,hashlib,json,os,pathlib,re,shutil,subprocess,sys,time
SERVER=pathlib.Path('/opt/minecraft/server')
STAGE=pathlib.Path(sys.argv[1]).resolve()
EXPECTED={
 'plugins/Alley-2.2.15-MatchExitFix.jar':'703bc076a774ab0288be79b44bc7ccdb11d9aa86469350ab93b96e8f37bf31f4',
 'plugins/CommandNPC-Fix.jar':'e37c3e053a94d91865b5125c58515b2a8fb11d084de1f2293cbfbedbf76ca9a8',
 'plugins/ApexBuildModes.jar':'578dec07c763f9460d61bb0f33b2c9061ced87f544f564ccff8bd5914d469e7a',
 'plugins/ApexParty-3.4.0.jar':'982ce1be06fc6d3d9e6cf20dad81ad23cc09bedf1ba0a6fb9de5ad067e626e50',
}
FILES=['plugins/Alley/settings.yml','plugins/CommandNPC/commands.yml',*EXPECTED]
def run(*a):subprocess.run(a,check=True)
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def install(source,dest):
 temp=dest.with_name('.'+dest.name+'.security-stage')
 shutil.copy2(source,temp)
 shutil.chown(temp,user='apex-minecraft',group='apex-minecraft')
 temp.chmod(0o644)
 os.replace(temp,dest)
def write_config(dest,text):
 temp=dest.with_name('.'+dest.name+'.security-stage')
 temp.write_text(text)
 shutil.chown(temp,user='apex-minecraft',group='apex-minecraft')
 temp.chmod(dest.stat().st_mode & 0o777)
 os.replace(temp,dest)
def stop():
 run('systemctl','stop','apex-minecraft.service')
 check=subprocess.run(['pgrep','-u','apex-minecraft','-x','java'],capture_output=True)
 if check.returncode==0:raise RuntimeError('JVM remains after graceful stop; refusing replacement')
def start():
 log=SERVER/'logs/latest.log'
 previous=log.read_text(errors='replace') if log.exists() else ''
 run('systemctl','start','apex-minecraft.service')
 for _ in range(240):
  time.sleep(.5)
  text=log.read_text(errors='replace') if log.exists() else ''
  if previous and text.startswith(previous):text=text[len(previous):]
  if any(s in text for s in ['Error occurred while enabling','Could not load \'plugins/ApexDuels','InvalidConfigurationException']):
   raise RuntimeError('Plugin startup error, rolling back')
  if 'Done (' in text:return text
 raise TimeoutError('Server startup timeout')
with pathlib.Path('/opt/minecraft/ci/lock').open('a') as lock:
 fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
 manifest=json.loads((STAGE/'manifest.json').read_text())
 for name,value in manifest.items():assert digest(STAGE/name)==value,name
 for name,value in EXPECTED.items():assert digest(SERVER/name)==value,'Production JAR changed: '+name
 assert not (SERVER/'plugins/ApexDuels.jar').exists(),'ApexDuels.jar already exists'
 settings=(SERVER/'plugins/Alley/settings.yml').read_text()
 assert len(re.findall(r'(?m)^  auto-update: true$',settings))==1,'Unexpected auto-update configuration'
 settings=settings.replace('  auto-update: true','  auto-update: false',1)
 settings=settings.replace('Alley:','APEX Duels:')
 commands=(SERVER/'plugins/CommandNPC/commands.yml').read_text()
 lines=[];count=0
 for line in commands.splitlines():
  if '~~~' in line:
   parts=line.split('~~~')
   assert len(parts)==9,'Unexpected NPC command serialization'
   if parts[5]=='true':count+=1
   parts[5]='false';line='~~~'.join(parts)
  lines.append(line)
 assert count==1,'Unexpected OP flag count'
 commands='\n'.join(lines)+'\n'
 backup=pathlib.Path('/opt/minecraft/backups')/('security-hardening-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S'))
 backup.mkdir(mode=0o700)
 for name in FILES:
  dst=backup/name;dst.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(SERVER/name,dst)
 shutil.copy2(SERVER/'logs/latest.log',backup/'console-before.log')
 (backup/'manifest.json').write_text(json.dumps(manifest,indent=2))
 print('BACKUP',backup,flush=True)
 stop()
 try:
  for name in ['ApexDuels.jar','CommandNPC-Fix.jar','ApexBuildModes.jar','ApexParty-3.4.0.jar']:
   dest=SERVER/'plugins'/name
   install(STAGE/name,dest)
  (SERVER/'plugins/Alley-2.2.15-MatchExitFix.jar').unlink()
  write_config(SERVER/'plugins/Alley/settings.yml',settings)
  write_config(SERVER/'plugins/CommandNPC/commands.yml',commands)
  text=start()
  (backup/'APPLIED').write_text(datetime.datetime.now().isoformat())
  print('SECURITY_HARDENING_APPLIED',backup,flush=True)
  print('\n'.join(l for l in text.splitlines() if 'ApexDuels' in l or 'CommandNPC' in l or 'Done (' in l)[-3500:])
 except BaseException:
  stop()
  (SERVER/'plugins/ApexDuels.jar').unlink(missing_ok=True)
  for name in FILES:install(backup/name,SERVER/name)
  start()
  print('SECURITY_HARDENING_ROLLED_BACK',backup,flush=True)
  raise
