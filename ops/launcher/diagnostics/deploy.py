import pathlib,shutil,subprocess,time,fcntl
root=pathlib.Path('/var/www/mc-apex.ru/mc-apex/backend');stage=pathlib.Path('/opt/apex-updates/diagnostics');lock=open('/opt/apex-updates/backend-deploy.lock','a');fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
backup=pathlib.Path('/opt/apex-backups')/('launcher-diagnostics-'+time.strftime('%Y%m%d-%H%M%S'));backup.mkdir(parents=True)
def patch(relative,old,new):
 p=root/relative;s=p.read_text()
 if new in s:return
 assert old in s,relative
 b=backup/relative;b.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,b);p.write_text(s.replace(old,new));subprocess.run(['php','-l',str(p)],check=True)
target=root/'app/Domains/Minecraft/Controllers/Api/LauncherDiagnosticController.php'
assert not target.exists(),'Already deployed'
shutil.copy2(stage/'LauncherDiagnosticController.php',target)
patch('app/Domains/Chat/Models/MessageAttachment.php','    public function getUrlAttribute(): string',"    public function storageDisk(): string\n    {\n        return str_starts_with($this->path, 'launcher-diagnostics/') ? 'local' : 'public';\n    }\n\n    public function getUrlAttribute(): string")
p=root/'app/Domains/Chat/Models/MessageAttachment.php';s=p.read_text();old="return asset('storage/' . $this->path);";old=old if old in s else "return asset('storage/'.$this->path);";assert old in s;p.write_text(s.replace(old,"return $this->storageDisk() === 'local' ? url('/api/chat/attachments/'.$this->id.'/download') : asset('storage/'.$this->path);"))
patch('app/Domains/Chat/Services/ChatService.php',"abort_unless(Storage::disk('public')->exists($attachment->path), 404);","abort_unless(Storage::disk($attachment->storageDisk())->exists($attachment->path), 404);")
patch('app/Domains/Chat/Controllers/Api/ChatController.php',"return Storage::disk('public')\n            ->download($path, $attachment->original_name);","return Storage::disk($attachment->storageDisk())\n            ->download($path, $attachment->original_name);")
p=root/'routes/api.php';shutil.copy2(p,backup/'api.php');s=p.read_text();assert 'LauncherDiagnosticController' not in s;p.write_text(s+"\nRoute::post('/launcher/diagnostics', \\App\\Domains\\Minecraft\\Controllers\\Api\\LauncherDiagnosticController::class)->middleware(['auth:sanctum', 'not.banned', 'throttle:5,60']);\n")
subprocess.run(['php','artisan','route:cache'],cwd=root,check=True)
print('PRIVATE_DIAGNOSTIC_REPORTS_DEPLOYED backup='+str(backup))
