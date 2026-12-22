import pathlib,subprocess,shutil,time,fcntl,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/workshop-precision');backup=pathlib.Path('/opt/apex-backups')/('workshop-precision-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
locks=[]
for name in ['backend','frontend']:
 handle=open('/opt/apex-updates/'+name+'-deploy.lock','a');fcntl.flock(handle,fcntl.LOCK_EX|fcntl.LOCK_NB);locks.append(handle)
for src,dest in {'WorkshopDocument.php':'backend/app/Domains/Minecraft/Services/WorkshopDocument.php','skinRenderer.js':'launcher/src/skinRenderer.js','workshopRenderer.js':'launcher/src/workshopRenderer.js','workshopTools.js':'launcher/src/workshopTools.js'}.items():
 target=root/dest;target.parent.mkdir(parents=True,exist_ok=True)
 if target.exists():
  old=backup/dest;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,old)
 shutil.copy2(stage/src,target)
 if target.suffix=='.php':subprocess.run(['php','-l',str(target)],check=True)
subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist')],cwd=root/'frontend',check=True,stdout=open(stage/'build.log','w'),stderr=subprocess.STDOUT)
shutil.copy2(root/'frontend/dist/index.html',backup/'index.html')
for source in (stage/'dist/assets').rglob('*'):
 if source.is_file():
  dest=root/'frontend/dist/assets'/source.relative_to(stage/'dist/assets');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,dest)
shutil.copy2(stage/'dist/index.html',root/'frontend/dist/index.html.new');os.replace(root/'frontend/dist/index.html.new',root/'frontend/dist/index.html')
print('WORKSHOP_TEXTURES_DEPLOYED backup='+str(backup))
