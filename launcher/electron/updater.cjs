const {t:__t}=require('./i18n.cjs');
const fs = require('node:fs/promises');
const path = require('node:path');
const { verify, createHash } = require('node:crypto');
const { execFile } = require('node:child_process');
const exec = require('node:util').promisify(execFile);
const ENDPOINT = 'https://mc-apex.ru/launcher/update.json';

function newer(a, b) {
  if (!/^\d+\.\d+\.\d+$/.test(a) || !/^\d+\.\d+\.\d+$/.test(b)) return false;
  const x = a.split('.').map(Number), y = b.split('.').map(Number);
  for (let i = 0; i < 3; i++) { if (x[i] > y[i]) return true; if (x[i] < y[i]) return false; }
  return false;
}
function verifyManifest(envelope, key, current) {
  if (!envelope || typeof envelope.payload !== 'string' || typeof envelope.signature !== 'string' || envelope.payload.length > 16000) throw new Error(__t("Некорректное обновление"));
  const payload = Buffer.from(envelope.payload, 'base64');
  if (!verify(null, payload, key, Buffer.from(envelope.signature, 'base64'))) throw new Error(__t("Неверная цифровая подпись обновления"));
  const m = JSON.parse(payload.toString('utf8')), url = new URL(m.url);
  if (url.origin !== 'https://mc-apex.ru' || !/^\/launcher\/releases\/[a-zA-Z0-9._-]+\.zip$/.test(url.pathname) || url.search || url.hash || url.username || url.password || !/^\d+\.\d+\.\d+$/.test(m.version) || !/^[a-f0-9]{64}$/.test(m.sha256) || !Number.isSafeInteger(m.size) || m.size < 1000000 || m.size > 512 * 1024 * 1024) throw new Error(__t("Небезопасный пакет обновления"));
  return newer(m.version, current) ? m : null;
}
function safeEntry(name) {
  return typeof name === 'string' && name.length < 1024 && !name.includes('\\') && !name.includes(':') && !name.startsWith('/') && name.split('/').every(p => p !== '.' && p !== '..') && !/[\x00-\x1f]/.test(name);
}
async function inspectArchive(file) {
  const { open } = require('@xmcl/unzip');
  const zip = await open(file, { lazyEntries: true, autoClose: false });
  let count = 0, total = 0;
  try {
    await new Promise((resolve, reject) => {
      zip.on('error', reject);
      zip.on('entry', entry => {
        count++; total += entry.uncompressedSize;
        const mode = (entry.externalFileAttributes >>> 16) & 0xf000;
        if (!safeEntry(entry.fileName) || mode === 0xa000 || count > 30000 || total > 1500 * 1024 * 1024) { reject(new Error(__t("Недопустимый путь в обновлении"))); return; }
        zip.readEntry();
      });
      zip.on('end', resolve); zip.readEntry();
    });
  } finally { zip.close(); }
}
function quote(value) { return "'" + value.replace(/'/g, "''") + "'"; }

class LauncherUpdater {
  constructor({ root, version, appDirectory, executable, emit, platform = process.platform, fetchImpl = fetch }) {
    Object.assign(this, { root, version, executable, emit, platform });
    this.appDirectory = path.resolve(appDirectory); this.fetch = fetchImpl;
    this.status = { phase: 'idle' }; this.busy = false; this.ready = null; this.restart = false;
  }
  update(value) { this.status = { ...this.status, ...value }; this.emit({ launcherUpdate: this.status }); }
  async check() {
    if (this.platform !== 'win32' || this.busy || this.ready) return;
    this.busy = true;
    this.update({phase: 'checking', message: ''});
    try {
      const response = await this.fetch(ENDPOINT, { signal: AbortSignal.timeout(15000), cache: 'no-store' });
      if (!response.ok) throw new Error(__t("Сервер обновлений недоступен"));
      const key = await fs.readFile(path.join(__dirname, '../resources/client/update-key.pem'));
      const text = await response.text(); if (text.length > 24000) throw new Error(__t("Слишком большой манифест"));
      const manifest = verifyManifest(JSON.parse(text), key, this.version);
      if (!manifest) { this.update({ phase: 'current', version:this.version, checkedAt:Date.now() }); return; }
      this.update({ phase: 'downloading', version: manifest.version, progress: 0 });
      const dir = path.join(this.root, 'updates', manifest.version); await fs.mkdir(dir, { recursive: true });
      const zip = path.join(dir, 'update.zip'); let cached = false;
      try { const data = await fs.readFile(zip); cached = data.length === manifest.size && createHash('sha256').update(data).digest('hex') === manifest.sha256; } catch {}
      if (!cached) {
        const result = await this.fetch(manifest.url, { signal: AbortSignal.timeout(10 * 60 * 1000), redirect: 'error' });
        if (!result.ok || !result.body) throw new Error(__t("Не удалось скачать обновление"));
        const handle = await fs.open(zip + '.part', 'w', 0o600), hash = createHash('sha256'); let received = 0, last = 0;
        try {
          for await (const chunk of result.body) {
            received += chunk.length; if (received > manifest.size) throw new Error(__t("Неверный размер обновления"));
            hash.update(chunk); await handle.write(chunk);
            if (Date.now() - last > 300) { this.update({ progress: Math.round(received * 100 / manifest.size) }); last = Date.now(); }
          }
        } finally { await handle.close(); }
        if (received !== manifest.size || hash.digest('hex') !== manifest.sha256) throw new Error(__t("Обновление повреждено"));
        await fs.rename(zip + '.part', zip);
      }
      await inspectArchive(zip); this.update({ phase: 'preparing', progress: 100 });
      const stage = path.join(dir, 'app-' + Date.now());
      const command = `$ErrorActionPreference='Stop'; $ProgressPreference='SilentlyContinue'; Add-Type -AssemblyName System.IO.Compression.FileSystem; [IO.Compression.ZipFile]::ExtractToDirectory(${quote(zip)},${quote(stage)}); if(!(Test-Path -LiteralPath ${quote(path.join(stage, this.executable))})){throw 'Invalid application archive'}`;
      await exec('powershell.exe', ['-NoProfile', '-NonInteractive', '-EncodedCommand', Buffer.from(command, 'utf16le').toString('base64')], { windowsHide: true, timeout: 180000 });
      this.ready = { stage, manifest }; this.update({ phase: 'ready', version: manifest.version, progress: 100 });
    } catch (error) { this.update({ phase: 'error', message: error.message }); }
    finally { this.busy = false; }
  }
  async apply(pid) {
    if (!this.ready || this.platform !== 'win32') return false;
    if (!Number.isSafeInteger(pid) || pid < 1) throw new Error(__t("Неверный процесс"));
    const target = this.appDirectory, stage = path.resolve(this.ready.stage), parent = path.dirname(target), backup = target + '.apex-backup-' + Date.now();
    if (target === parent || path.dirname(backup) !== parent || !stage.startsWith(path.resolve(this.root, 'updates') + path.sep)) throw new Error(__t("Неверная папка обновления"));
    if(!['win-unpacked','apex client','apex launcher','apex-launcher'].includes(path.basename(target).toLowerCase()))throw new Error(__t("Автообновление доступно в установленной версии APEX Client"));
    const diskFs = process.versions.electron ? require('original-fs').promises : fs;
    await diskFs.access(path.join(target,'resources','app.asar'));
    const script = path.join(this.root, 'updates', 'apply-' + Date.now() + '.ps1');
    const text = `$ErrorActionPreference='Stop'
$target=${quote(target)}
$stage=${quote(stage)}
$backup=${quote(backup)}
$parent=${quote(parent)}
if([IO.Path]::GetFullPath($target) -ne ${quote(target)} -or [IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($backup)) -ne $parent){exit 2}
if((Get-Item -LiteralPath $target).Attributes -band [IO.FileAttributes]::ReparsePoint){exit 3}
$process=Get-Process -Id ${pid} -ErrorAction SilentlyContinue
[IO.File]::WriteAllText(${quote(script+'.ready')},'ready')
if($process){$process.WaitForExit()}
Start-Sleep -Milliseconds 800
try {
 Move-Item -LiteralPath $target -Destination $backup
 Move-Item -LiteralPath $stage -Destination $target
 ${this.restart ? `Start-Process -FilePath (Join-Path $target ${quote(this.executable)}) -WorkingDirectory $target -WindowStyle Hidden` : ''}
} catch {
 if(!(Test-Path -LiteralPath $target) -and (Test-Path -LiteralPath $backup)){Move-Item -LiteralPath $backup -Destination $target}
 $_ | Out-File -LiteralPath ${quote(path.join(this.root, 'updates', 'apply-error.log'))}
 exit 1
}
`;
    await fs.writeFile(script, text, { mode: 0o600 });
    const helperCommand='powershell.exe -NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand '+Buffer.from(text,'utf16le').toString('base64');
    const bootstrap=`$ErrorActionPreference='Stop'; $startup=New-CimInstance -ClassName Win32_ProcessStartup -ClientOnly -Property @{ShowWindow=[uint16]0}; $result=Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{CommandLine=${quote(helperCommand)};ProcessStartupInformation=$startup}; if($result.ReturnValue -ne 0){throw 'Cannot launch updater helper'}`;
    await exec('powershell.exe',['-NoProfile','-NonInteractive','-EncodedCommand',Buffer.from(bootstrap,'utf16le').toString('base64')],{cwd:path.dirname(script),windowsHide:true,timeout:15000});
    let acknowledged=false;
    for(let i=0;i<50;i++){if(await fs.stat(script+'.ready').catch(()=>null)){acknowledged=true;break;}await new Promise(r=>setTimeout(r,100));}
    if(!acknowledged)throw new Error(__t("Не удалось запустить установщик обновления"));
    return true;
  }
}
module.exports = { LauncherUpdater, verifyManifest, newer, safeEntry, inspectArchive };
