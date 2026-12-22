import pathlib,subprocess,shutil,time,fcntl,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/workshop')
backend=root/'backend'
locks=[]
for name in ['backend','frontend']:
 handle=open('/opt/apex-updates/'+name+'-deploy.lock','a');fcntl.flock(handle,fcntl.LOCK_EX|fcntl.LOCK_NB);locks.append(handle)
backup=pathlib.Path('/opt/apex-backups')/('workshop-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
paths={
'WorkshopController.php':'backend/app/Domains/Minecraft/Controllers/Api/WorkshopController.php',
'WorkshopDocument.php':'backend/app/Domains/Minecraft/Services/WorkshopDocument.php',
'ClientCosmeticService.php':'backend/app/Domains/Minecraft/Services/ClientCosmeticService.php',
'2026_12_13_101837_create_cosmetic_workshop_tables.php':'backend/database/migrations/2026_12_13_101837_create_cosmetic_workshop_tables.php',
'WorkshopReview.vue':'frontend/src/components/admin/WorkshopReview.vue',
'skinRenderer.js':'launcher/src/skinRenderer.js',
'workshopRenderer.js':'launcher/src/workshopRenderer.js',
}
for src,dest in paths.items():
 target=root/dest;target.parent.mkdir(parents=True,exist_ok=True)
 if target.exists():
  old=backup/dest;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,old)
 shutil.copy2(stage/src,target)
 if target.suffix=='.php':subprocess.run(['php','-l',str(target)],check=True,stdout=subprocess.DEVNULL)
routes=backend/'routes/api.php';shutil.copy2(routes,backup/'api.php');s=routes.read_text()
if "prefix('launcher/workshop')" not in s:routes.write_text(s+'\n'+(stage/'routes.php').read_text())
access=backend/'app/Domains/Users/Support/StaffAccess.php';shutil.copy2(access,backup/'StaffAccess.php');s=access.read_text()
if "'shop-rewards', 'workshop'" not in s:
 old="'shop-items', 'shop-rewards' => 'shop'";assert old in s;s=s.replace(old,"'shop-items', 'shop-rewards', 'workshop' => 'shop'");access.write_text(s)
shop=root/'frontend/src/components/admin/AdminShop.vue';shutil.copy2(shop,backup/'AdminShop.vue');s=shop.read_text()
if 'WorkshopReview' not in s:
 s=s.replace('<script setup>',"<script setup>\nimport WorkshopReview from './WorkshopReview.vue'")
 needle='      <button :class="{ active: tab === \'rewards\' }"';assert needle in s
 s=s.replace(needle,'      <button :class="{ active: tab === \'workshop\' }" @click="tab = \'workshop\'">Мастерская</button>\n'+needle)
 needle='    <p v-if="loading"';assert needle in s
 s=s.replace(needle,'    <WorkshopReview v-if="tab === \'workshop\'" />\n'+needle);shop.write_text(s)
subprocess.run(['php','artisan','migrate','--force','--path=database/migrations/2026_12_13_101837_create_cosmetic_workshop_tables.php'],cwd=backend,check=True)
subprocess.run(['php','artisan','config:cache'],cwd=backend,check=True)
subprocess.run(['php','artisan','route:cache'],cwd=backend,check=True)
subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist')],cwd=root/'frontend',check=True,stdout=open(stage/'build.log','w'),stderr=subprocess.STDOUT)
shutil.copy2(root/'frontend/dist/index.html',backup/'index.html')
for source in (stage/'dist/assets').rglob('*'):
 if source.is_file():
  dest=root/'frontend/dist/assets'/source.relative_to(stage/'dist/assets');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,dest)
shutil.copy2(stage/'dist/index.html',root/'frontend/dist/index.html.new');os.replace(root/'frontend/dist/index.html.new',root/'frontend/dist/index.html')
print('WORKSHOP_DEPLOYED backup='+str(backup))
