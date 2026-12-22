import pathlib,hashlib,subprocess
public=pathlib.Path('/var/www/mc-apex.ru/mc-apex/frontend/dist/launcher/releases').resolve()
roots=[pathlib.Path('/opt/apex-updates').resolve(),pathlib.Path('/opt/apex-launcher-releases').resolve()]
removed=0
for root in roots:
 for source in root.rglob('*'):
  if source.is_symlink() or not source.is_file() or source.suffix not in ['.zip','.exe'] or not source.name.startswith('APEX-Launcher-'):continue
  target=public/source.name
  if not target.is_file() or target.is_symlink():continue
  size=source.stat().st_size
  if size!=target.stat().st_size:continue
  def checksum(p):
   digest=hashlib.sha256()
   with p.open('rb') as f:
    for block in iter(lambda:f.read(1024*1024),b''):digest.update(block)
   return digest.digest()
  if checksum(source)!=checksum(target):continue
  assert source.resolve().is_relative_to(root)
  source.unlink();removed+=size
  print('REMOVED_VERIFIED_DUPLICATE',str(source),size)
print('DUPLICATE_BYTES_FREED',removed)
subprocess.run(['journalctl','--rotate'],check=True)
subprocess.run(['journalctl','--vacuum-size=150M'],check=True)
subprocess.run(['apt-get','clean'],check=True)
subprocess.run(['df','-h','/'],check=True)
