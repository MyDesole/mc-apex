"""Remove superseded build artifacts; retain live files, user data and three client versions."""
import base64,collections,fcntl,hashlib,json,os,pathlib,re,shutil,time
root=pathlib.Path('/var/www/mc-apex.ru').resolve()
live=(root/'mc-apex').resolve()
launcher=(live/'frontend/dist/launcher').resolve()
public=(launcher/'releases').resolve()
staging=pathlib.Path('/opt/apex-updates').resolve()
manifest=(launcher/'update.json').read_bytes()
payload=json.loads(base64.b64decode(json.loads(manifest)['payload']))
active=payload['version']
from urllib.parse import urlsplit,unquote
active_zip=public/pathlib.Path(unquote(urlsplit(payload['url']).path)).name
def checksum(p):
 h=hashlib.sha256()
 with p.open('rb') as f:
  for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
 return h.hexdigest()
assert active_zip.is_file() and checksum(active_zip)==payload['sha256']
installer=launcher/'APEX-Launcher-Setup.exe'
assert installer.is_symlink() and installer.resolve().is_relative_to(public)
installer_target=installer.resolve()
assert active in installer_target.name and installer_target.is_file()
active_cwd=[]
for proc in pathlib.Path('/proc').iterdir():
 if proc.name.isdigit():
  try:active_cwd.append(pathlib.Path(os.readlink(proc/'cwd')).resolve())
  except (OSError,ValueError):pass
def inactive(p):
 return not any(x.is_relative_to(p) for x in active_cwd)
pattern=re.compile(r'^APEX-(?:Launcher|Client)(?:-Setup)?-(\d+\.\d+\.\d+)-x64\.(?:zip|exe)(?:\.blockmap)?$')
versions={m.group(1) for p in public.iterdir() if (m:=pattern.fullmatch(p.name))}
key=lambda v:tuple(map(int,v.split('.')))
keep=set(sorted(versions,key=key,reverse=True)[:3]);keep.add(active)
records=[];total=collections.Counter()
def remove_file(p,allowed,category):
 assert not p.is_symlink() and p.is_file()
 target=p.resolve()
 assert target.is_relative_to(allowed) and target not in (active_zip,installer_target)
 size=p.stat().st_size
 p.unlink();records.append({'path':str(p),'bytes':size,'category':category});total[category]+=size
def remove_build(p,allowed):
 assert not p.is_symlink() and p.is_dir()
 target=p.resolve()
 assert target.is_relative_to(allowed) and target!=allowed and not live.is_relative_to(target)
 assert inactive(target) and (p/'index.html').is_file() and (p/'assets').is_dir()
 # The directory must be a static frontend build, never a Laravel checkout or user uploads.
 assert not any((p/n).exists() for n in ('artisan','.env','storage','backend','node_modules'))
 size=sum(f.stat().st_size for f in p.rglob('*') if f.is_file() and not f.is_symlink())
 shutil.rmtree(p)
 records.append({'path':str(p),'bytes':size,'category':'old_static_builds'});total['old_static_builds']+=size
with pathlib.Path('/run/lock/apex-artifact-cleanup.lock').open('a') as lock:
 fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
 before=shutil.disk_usage('/').free
 for p in list(public.iterdir()):
  m=pattern.fullmatch(p.name)
  if m and m.group(1) not in keep:remove_file(p,public,'superseded_client_versions')
 for stage in root.iterdir():
  if not stage.is_dir() or stage.is_symlink() or stage==live or 'stage' not in stage.name:continue
  if time.time()-stage.stat().st_mtime<7*86400 or not inactive(stage.resolve()):continue
  for name in ['previous','previous-dist','dist','dist.old','frontend/dist']:
   p=stage/name
   if p.is_dir() and not p.is_symlink() and (p/'index.html').is_file() and (p/'assets').is_dir():
    remove_build(p,stage.resolve())
 for p in list(staging.rglob('*')):
  if p.is_symlink():continue
  if p.is_dir() and p.name in ('dist','dist-polish','dist.next','dist.old'):
   if time.time()-p.stat().st_mtime>3*86400 and inactive(p.resolve()) and (p/'index.html').is_file() and (p/'assets').is_dir():
    remove_build(p,staging)
 # Remove archived release binaries only when superseded, or exactly duplicated in the retained public releases.
 for archive_root in [staging,pathlib.Path('/opt/apex-launcher-releases').resolve()]:
  for p in list(archive_root.rglob('*')):
   if p.is_symlink() or not p.is_file():continue
   m=pattern.fullmatch(p.name)
   if not m or not inactive(p.parent.resolve()):continue
   if m.group(1) not in keep and key(m.group(1))<key(active):
    remove_file(p,archive_root,'superseded_staged_binaries')
   else:
    copy=public/p.name
    if copy.is_file() and not copy.is_symlink() and copy.stat().st_size==p.stat().st_size and checksum(copy)==checksum(p):
     remove_file(p,archive_root,'verified_duplicate_binaries')
 # Recent deployment backups can contain hard-linked archives of every historical client.
 # Retain their source and current rollback builds; prune only obsolete launcher binaries.
 for stage in root.iterdir():
  if not stage.is_dir() or stage.is_symlink() or stage==live:continue
  if 'stage' not in stage.name and not (stage.name.startswith('.') and 'release' in stage.name):continue
  resolved=stage.resolve()
  assert resolved.is_relative_to(root) and not resolved.is_relative_to(live)
  if not inactive(resolved):continue
  for release_dir in list(stage.rglob('releases')):
   if release_dir.is_symlink() or not release_dir.is_dir() or release_dir.parent.name!='launcher':continue
   for p in list(release_dir.iterdir()):
    m=pattern.fullmatch(p.name)
    if m and m.group(1) not in keep and key(m.group(1))<key(active):
     remove_file(p,resolved,'superseded_backup_client_versions')
 assert (launcher/'update.json').read_bytes()==manifest
 assert checksum(active_zip)==payload['sha256'] and installer.resolve()==installer_target and installer_target.is_file()
 report={'active':active,'retained_versions':sorted(keep,key=key),'removed':records,'bytes_by_category':dict(total),'actual_disk_free_increase':shutil.disk_usage('/').free-before}
 out=pathlib.Path('/root/apex-disk-cleanup-'+time.strftime('%Y%m%d-%H%M%S')+'.json')
 out.write_text(json.dumps(report,ensure_ascii=False,indent=2));out.chmod(0o600)
 print(json.dumps({k:v for k,v in report.items() if k!='removed'},ensure_ascii=False,indent=2))
 print('REPORT',out)
