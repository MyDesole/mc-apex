import pathlib,shutil,subprocess,fcntl,time
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex/backend');stage=pathlib.Path('/opt/apex-updates/client-accounts')
lock=open('/opt/apex-updates/backend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
backup=pathlib.Path('/opt/apex-backups')/('client-accounts-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
for src,dest in {'LauncherAccountController.php':'app/Domains/Minecraft/Controllers/Api/LauncherAccountController.php','ClientCosmeticService.php':'app/Domains/Minecraft/Services/ClientCosmeticService.php','client-cosmetics.json':'resources/client-cosmetics.json'}.items():
 target=root/dest
 if target.exists():
  old=backup/dest;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,old)
 shutil.copy2(stage/src,target)
 if target.suffix=='.php':subprocess.run(['php','-l',str(target)],check=True,stdout=subprocess.DEVNULL)
services=root/'config/services.php';shutil.copy2(services,backup/'services.php');s=services.read_text()
if "'microsoft' =>" not in s:
 i=s.rfind('];');services.write_text(s[:i]+"    'microsoft' => ['client_id' => env('MICROSOFT_CLIENT_ID')],\n"+s[i:])
routes=root/'routes/api.php';shutil.copy2(routes,backup/'api.php');s=routes.read_text()
if 'LauncherAccountController' not in s:routes.write_text(s+'\n'+(stage/'routes.php').read_text())
subprocess.run(['php','artisan','config:cache'],cwd=root,check=True)
subprocess.run(['php','artisan','route:cache'],cwd=root,check=True)
print('CLIENT_ACCOUNTS_API_DEPLOYED backup='+str(backup))
