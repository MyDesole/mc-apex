import pathlib,shutil,subprocess,fcntl,time
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex/backend');stage=pathlib.Path('/opt/apex-updates/client-cosmetics')
lock=open('/opt/apex-updates/backend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
backup=pathlib.Path('/opt/apex-backups')/('client-cosmetics-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
files={'ClientCosmeticController.php':'app/Domains/Minecraft/Controllers/Api/ClientCosmeticController.php','ClientCosmeticService.php':'app/Domains/Minecraft/Services/ClientCosmeticService.php','client_cosmetics.php':'config/client_cosmetics.php','client-cosmetics.json':'resources/client-cosmetics.json','2026_12_13_085344_create_client_cosmetics_table.php':'database/migrations/2026_12_13_085344_create_client_cosmetics_table.php'}
for src,dest in files.items():
 target=root/dest
 if target.exists():
  old=backup/dest;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,old)
 target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(stage/src,target)
 if target.suffix=='.php':subprocess.run(['php','-l',str(target)],check=True,stdout=subprocess.DEVNULL)
routes=root/'routes/api.php';shutil.copy2(routes,backup/'api.php');s=routes.read_text();new=(stage/'routes.php').read_text()
if 'ClientCosmeticController' not in s:routes.write_text(s+'\n'+new)
subprocess.run(['php','artisan','migrate','--force','--path=database/migrations/2026_12_13_085344_create_client_cosmetics_table.php'],cwd=root,check=True)
subprocess.run(['php','artisan','config:cache'],cwd=root,check=True)
subprocess.run(['php','artisan','route:cache'],cwd=root,check=True)
print('CLIENT_COSMETICS_API_DEPLOYED backup='+str(backup))
