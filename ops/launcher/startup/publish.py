import pathlib,hashlib,json,base64,shutil,os,time,fcntl
stage=pathlib.Path('/opt/apex-updates/launcher-0.15.1')
public=pathlib.Path('/var/www/mc-apex.ru/mc-apex/frontend/dist/launcher')
lock=open('/opt/apex-updates/frontend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
manifest=json.loads((stage/'update.json').read_text());release=json.loads(base64.b64decode(manifest['payload']))
assert release['version']=='0.15.1'
files=json.loads((stage/'checksums.json').read_text())
for name,expected in files.items():
 assert name in ['APEX-Launcher-0.15.1-x64.zip','APEX-Launcher-Setup-0.15.1-x64.exe']
 assert hashlib.sha256((stage/name).read_bytes()).hexdigest()==expected
assert files['APEX-Launcher-0.15.1-x64.zip']==release['sha256']
assert (stage/'APEX-Launcher-0.15.1-x64.zip').stat().st_size==release['size']
backup=pathlib.Path('/opt/apex-backups')/('launcher-release-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
shutil.copy2(public/'update.json',backup/'update.json')
for name in files:
 destination=public/'releases'/name
 assert not destination.exists(),'Release already exists'
 shutil.copy2(stage/name,destination)
 shutil.copy2(stage/'checksums.json',public/'releases/checksums-0.15.1.json')
link=public/'APEX-Launcher-Setup.exe'
if link.is_symlink():(backup/'download-symlink.txt').write_text(os.readlink(link))
assert not link.exists() or link.is_symlink()
os.symlink('releases/APEX-Launcher-Setup-0.15.1-x64.exe',public/'APEX-Launcher-Setup.exe.new');os.replace(public/'APEX-Launcher-Setup.exe.new',link)
shutil.copy2(stage/'update.json',public/'update.json.new');os.replace(public/'update.json.new',public/'update.json')
print('LAUNCHER_0_15_1_PUBLISHED backup='+str(backup))
