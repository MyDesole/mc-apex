import pathlib,json,shutil,subprocess,fcntl,time,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/donations-20261214')
locks=[]
for name in ['backend','frontend']:
 lock=open('/opt/apex-updates/'+name+'-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB);locks.append(lock)
patches=json.loads((stage/'patches.json').read_text());newfiles=json.loads((stage/'files.json').read_text())
changed={}
for rel,old,new in patches:
 s=changed.get(rel,(root/rel).read_text())
 if new not in s:
  assert old in s,'Patch context missing: '+rel
  s=s.replace(old,new,1)
 changed[rel]=s
routes=root/'backend/routes/api.php';s=routes.read_text();assert '// Paid statuses are separate' not in s,'Already deployed';changed['backend/routes/api.php']=s+'\n'+(stage/'routes.php').read_text()
for rel in newfiles:assert not (root/rel).exists(),'Unexpected existing file '+rel
backup=pathlib.Path('/opt/apex-backups')/('donations-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
for rel in changed:
 b=backup/rel;b.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(root/rel,b)
(backup/'newfiles.json').write_text(json.dumps(newfiles))
try:
 for rel in newfiles:
  target=root/rel;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(stage/'files'/rel,target)
 for rel,s in changed.items():(root/rel).write_text(s)
 for rel in newfiles+list(changed):
  if rel.endswith('.php'):subprocess.run(['php','-l',str(root/rel)],check=True,stdout=subprocess.DEVNULL)
 subprocess.run(['php','artisan','migrate','--force','--path=database/migrations/2026_12_14_160819_create_donation_orders_table.php'],cwd=root/'backend',check=True)
 subprocess.run(['php','artisan','route:cache'],cwd=root/'backend',check=True)
 subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist')],cwd=root/'frontend',check=True,stdout=open(stage/'build.log','w'),stderr=subprocess.STDOUT)
 dest=root/'frontend/dist';shutil.copy2(dest/'index.html',backup/'index.html')
 for source in (stage/'dist/assets').rglob('*'):
  if source.is_file():
   p=dest/'assets'/source.relative_to(stage/'dist/assets');p.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,p)
 shutil.copy2(stage/'dist/index.html',dest/'index.html.new');os.replace(dest/'index.html.new',dest/'index.html')
except Exception:
 for rel in changed:shutil.copy2(backup/rel,root/rel)
 for rel in newfiles:
  if (root/rel).exists():(root/rel).unlink()
 subprocess.run(['php','artisan','route:cache'],cwd=root/'backend')
 raise
print('DONATION_PREVIEW_DEPLOYED_REAL_SALES_DEFAULT_OFF backup='+str(backup))
