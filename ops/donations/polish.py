import pathlib,shutil,subprocess,fcntl,time,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/donations-20261214');locks=[]
for name in ['backend','frontend']:
 lock=open('/opt/apex-updates/'+name+'-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB);locks.append(lock)
backup=pathlib.Path('/opt/apex-backups')/('donations-perks-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
for rel in ['backend/app/Domains/Shop/Services/DonationService.php','frontend/src/views/shop/DonateView.vue','frontend/src/views/shop/DonateView.css']:
 p=backup/rel;p.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(root/rel,p);shutil.copy2(stage/'files'/rel,root/rel)
subprocess.run(['php','-l',str(root/'backend/app/Domains/Shop/Services/DonationService.php')],check=True)
subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist-polish')],cwd=root/'frontend',check=True,stdout=open(stage/'build-polish.log','w'),stderr=subprocess.STDOUT)
for p in (stage/'dist-polish/assets').rglob('*'):
 if p.is_file():shutil.copy2(p,root/'frontend/dist/assets'/p.relative_to(stage/'dist-polish/assets'))
p=root/'frontend/dist/index.html';shutil.copy2(p,backup/'index.html');shutil.copy2(stage/'dist-polish/index.html',p.with_suffix('.html.new'));os.replace(p.with_suffix('.html.new'),p)
print('DONATION_PERKS_PUBLISHED backup='+str(backup))
