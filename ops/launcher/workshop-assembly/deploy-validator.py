import pathlib,shutil,time,subprocess,fcntl,os
stage=pathlib.Path('/opt/apex-updates/workshop-assembly')
target=pathlib.Path('/var/www/mc-apex.ru/mc-apex/backend/app/Domains/Minecraft/Services/WorkshopDocument.php')
lock=open('/opt/apex-updates/backend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
source=stage/'WorkshopDocument.php';subprocess.run(['php','-l',str(source)],check=True)
backup=pathlib.Path('/opt/apex-backups')/('workshop-groups-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir();shutil.copy2(target,backup/target.name)
shutil.copy2(source,target.with_suffix('.php.new'));os.replace(target.with_suffix('.php.new'),target)
print('WORKSHOP_GROUP_VALIDATOR_DEPLOYED',backup)
