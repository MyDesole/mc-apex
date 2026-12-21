import pathlib,subprocess,shutil,time,fcntl,os
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex');stage=pathlib.Path('/opt/apex-updates/launcher-download-counter-20261213')
lock=open('/opt/apex-updates/frontend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
backup=pathlib.Path('/opt/apex-backups')/('launcher-download-counter-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
files={'LauncherDownloadController.php':'backend/app/Domains/Minecraft/Controllers/Api/LauncherDownloadController.php','LauncherDownloadService.php':'backend/app/Domains/Minecraft/Services/LauncherDownloadService.php','2026_12_13_020000_create_launcher_downloads_table.php':'backend/database/migrations/2026_12_13_020000_create_launcher_downloads_table.php','LauncherDownload.vue':'frontend/src/components/minecraft/LauncherDownload.vue','LauncherDownloadStats.vue':'frontend/src/components/admin/LauncherDownloadStats.vue','launcherDownloads.js':'frontend/src/services/minecraft/launcherDownloads.js'}
for src,dest in files.items():
 target=root/dest
 if target.exists():
  old=backup/dest;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(target,old)
 target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(stage/src,target)
for file in ['backend/routes/api.php','frontend/src/components/admin/AdminHome.vue','frontend/dist/index.html']:
 old=backup/file;old.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(root/file,old)
subprocess.run(['php','artisan','migrate','--force','--path=database/migrations/2026_12_13_020000_create_launcher_downloads_table.php'],cwd=root/'backend',check=True)
routes=root/'backend/routes/api.php';s=routes.read_text();assert 'LauncherDownloadController' not in s
needle="        Route::get('/site-settings', [SiteSettingsController::class, 'index']);";assert needle in s
s=s.replace(needle,"        Route::get('/site-settings/launcher-downloads', [\\App\\Domains\\Minecraft\\Controllers\\Api\\LauncherDownloadController::class, 'admin']);\n"+needle,1)
s+="\nRoute::get('/launcher/download', [\\App\\Domains\\Minecraft\\Controllers\\Api\\LauncherDownloadController::class, 'download'])->name('launcher.download')->middleware('throttle:30,1');\nRoute::get('/launcher/downloads', [\\App\\Domains\\Minecraft\\Controllers\\Api\\LauncherDownloadController::class, 'index'])->middleware('throttle:120,1');\n"
routes.write_text(s);subprocess.run(['php','artisan','route:cache'],cwd=root/'backend',check=True)
p=root/'frontend/src/components/admin/AdminHome.vue';s=p.read_text();assert 'LauncherDownloadStats' not in s;s=s.replace('<script setup>',"<script setup>\nimport LauncherDownloadStats from './LauncherDownloadStats.vue'",1)
needle='<button :class="{ active: tab === \'hero\' }"';assert needle in s;s=s.replace(needle,'<button :class="{ active: tab === \'launcher\' }" @click="tab = \'launcher\'">Лаунчер</button>\n      '+needle,1)
needle='<div v-if="tab === \'quick-actions\'"';assert needle in s;s=s.replace(needle,'<LauncherDownloadStats v-if="tab === \'launcher\'" />\n    '+needle,1)
s=s.replace('<button class="btn-save"','<button v-if="tab !== \'launcher\'" class="btn-save"',1);p.write_text(s)
subprocess.run(['npm','run','build','--','--outDir',str(stage/'dist')],cwd=root/'frontend',check=True,stdout=open(stage/'build.log','w'),stderr=subprocess.STDOUT)
for source in (stage/'dist/assets').rglob('*'):
 if source.is_file():
  dest=root/'frontend/dist/assets'/source.relative_to(stage/'dist/assets');dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,dest)
shutil.copy2(stage/'dist/index.html',root/'frontend/dist/index.html.new');os.replace(root/'frontend/dist/index.html.new',root/'frontend/dist/index.html')
print('LAUNCHER_DOWNLOAD_COUNTER_DEPLOYED backup='+str(backup))
