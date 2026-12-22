import pathlib,hashlib
stage=pathlib.Path('/opt/apex-updates/launcher-0.13.0').resolve()
public=pathlib.Path('/var/www/mc-apex.ru/mc-apex/frontend/dist/launcher/releases')
freed=0
for name in ['APEX-Launcher-0.13.0-x64.zip','APEX-Launcher-Setup-0.13.0-x64.exe']:
 source=stage/name;target=public/name
 assert source.resolve().is_relative_to(stage) and not source.is_symlink() and target.is_file()
 assert hashlib.sha256(source.read_bytes()).digest()==hashlib.sha256(target.read_bytes()).digest()
 freed+=source.stat().st_size;source.unlink()
print('VERIFIED_STAGE_DUPLICATES_FREED',freed)
