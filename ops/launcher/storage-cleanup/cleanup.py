import pathlib,re,json,base64,shutil,hashlib,subprocess
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex/frontend/dist/launcher').resolve();public=(root/'releases').resolve();staging=pathlib.Path('/opt/apex-updates').resolve()
release=json.loads(base64.b64decode(json.loads((root/'update.json').read_text())['payload']));active=release['version'];active_zip=public/pathlib.Path(release['url']).name
assert active_zip.is_file() and hashlib.sha256(active_zip.read_bytes()).hexdigest()==release['sha256']
link=root/'APEX-Launcher-Setup.exe';assert link.is_symlink() and link.resolve().is_relative_to(public) and active in link.resolve().name
pattern=re.compile(r'^APEX-Launcher(?:-Setup)?-(\d+\.\d+\.\d+)-x64\.(?:zip|exe)(?:\.blockmap)?$')
versions={m.group(1) for p in public.iterdir() if (m:=pattern.fullmatch(p.name))}
keep=set(sorted(versions,key=lambda v:tuple(map(int,v.split('.'))),reverse=True)[:3]);keep.add(active)
freed=0;counts={'old_release_files':0,'build_directories':0,'verified_duplicates':0}
for p in public.iterdir():
 match=pattern.fullmatch(p.name)
 if match and match.group(1) not in keep:
  assert not p.is_symlink() and p.resolve().is_relative_to(public) and p!=active_zip
  freed+=p.stat().st_size;p.unlink();counts['old_release_files']+=1
for p in list(staging.rglob('dist')):
 if p.is_symlink() or not p.is_dir() or not (p/'index.html').is_file():continue
 target=p.resolve();assert target.is_relative_to(staging) and target!=staging and not root.is_relative_to(target)
 size=sum(f.stat().st_size for f in p.rglob('*') if f.is_file() and not f.is_symlink());shutil.rmtree(p);freed+=size;counts['build_directories']+=1
old=pathlib.Path('/opt/apex-launcher-releases').resolve()
for p in old.rglob('*'):
 if not p.is_file() or p.is_symlink() or not pattern.fullmatch(p.name):continue
 # Old artifact folders are superseded; retain the active version even here.
 match=pattern.fullmatch(p.name)
 if match.group(1) in keep:continue
 assert p.resolve().is_relative_to(old);freed+=p.stat().st_size;p.unlink();counts['verified_duplicates']+=1
assert active_zip.is_file() and link.resolve().is_file()
print(json.dumps({'kept_versions':sorted(keep),'freed_bytes':freed,**counts}))
subprocess.run(['apt-get','clean'],check=True)
subprocess.run(['journalctl','--rotate'],check=True)
subprocess.run(['journalctl','--vacuum-size=150M'],check=True)
subprocess.run(['df','-h','/'],check=True)
