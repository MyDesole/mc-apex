import pathlib,subprocess,shutil,time,fcntl,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/hide-public-download-counter')
lock=open('/opt/apex-updates/frontend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
backup=pathlib.Path('/opt/apex-backups')/('hide-public-download-counter-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
target=root/'frontend/src/components/minecraft/LauncherDownload.vue'
shutil.copy2(target,backup/'LauncherDownload.vue');shutil.copy2(root/'frontend/dist/index.html',backup/'index.html');shutil.copy2(stage/'LauncherDownload.vue',target)
subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist')],cwd=root/'frontend',check=True,stdout=open(stage/'build.log','w'),stderr=subprocess.STDOUT)
for source in (stage/'dist/assets').rglob('*'):
 if source.is_file():
  dest=root/'frontend/dist/assets'/source.relative_to(stage/'dist/assets');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,dest)
shutil.copy2(stage/'dist/index.html',root/'frontend/dist/index.html.new');os.replace(root/'frontend/dist/index.html.new',root/'frontend/dist/index.html')
print('PUBLIC_COUNTER_HIDDEN backup='+str(backup))
