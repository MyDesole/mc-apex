import pathlib,os,re,shutil,time,subprocess
root=pathlib.Path('/var/www/mc-apex.ru').resolve();live=(root/'mc-apex').resolve();active=[]
for proc in pathlib.Path('/proc').iterdir():
 if proc.name.isdigit():
  try:active.append(pathlib.Path(os.readlink(proc/'cwd')).resolve())
  except (OSError,ValueError):pass
freed=0
for stage in root.iterdir():
 if not stage.is_dir() or stage.is_symlink() or not re.fullmatch(r'[a-z0-9-]+-stage-[A-Za-z0-9]+',stage.name) or time.time()-stage.stat().st_mtime<86400:continue
 resolved=stage.resolve();assert resolved.is_relative_to(root) and not resolved.is_relative_to(live)
 if any(p.is_relative_to(resolved) for p in active):continue
 for target in [stage/'node_modules',stage/'frontend/node_modules']:
  if not target.is_dir() or target.is_symlink():continue
  assert target.resolve().is_relative_to(resolved)
  size=sum(p.stat().st_size for p in target.rglob('*') if p.is_file() and not p.is_symlink())
  print('REMOVING_OLD_BUILD_DEPENDENCIES',str(target),size,flush=True)
  shutil.rmtree(target);freed+=size
print('BUILD_DEPENDENCY_BYTES_FREED',freed,flush=True)
subprocess.run(['df','-h','/'],check=True)
