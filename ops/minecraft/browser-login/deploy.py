#!/usr/bin/env python3
"""Install reviewed TAB assets on the existing server using a graceful restart."""
import datetime,fcntl,hashlib,json,os,pathlib,shutil,subprocess,time,re,urllib.request,urllib.error
SERVER=pathlib.Path('/opt/minecraft/server')
STAGE=pathlib.Path('/opt/minecraft/updates/apex-browser-login-20261212')
TARGETS={'ApexAuth.jar':'plugins/ApexAuth.jar'}
def run(*args):subprocess.run(args,check=True)
def pid():
    for path in pathlib.Path('/proc').iterdir():
        if not path.name.isdigit():continue
        try:
            if b'WindSpigot-2.1.4.jar' in (path/'cmdline').read_bytes() and (path/'cwd').resolve()==SERVER:return int(path.name)
        except (FileNotFoundError,PermissionError,ProcessLookupError):pass
    return None
def stop():
    current=pid()
    if current is None:return
    run('screen','-S','minecraft','-p','0','-X','stuff','stop\r')
    for _ in range(120):
        if pid() is None:return
        time.sleep(.5)
    raise RuntimeError('Graceful shutdown timed out; no force kill or files replaced')
def start(check_tab=True):
    logfile=SERVER/'logs/latest.log'
    before=logfile.read_text(errors='replace') if logfile.exists() else ''
    run('screen','-dmS','minecraft',str(SERVER/'start.sh'))
    for _ in range(360):
        time.sleep(.5)
        text=logfile.read_text(errors='replace') if logfile.exists() else ''
        # Accept only this boot, whether the logger appends or rotates latest.log.
        if before and text.startswith(before):text=text[len(before):]
        if check_tab and ('Error occurred while enabling ApexAuth' in text or 'ApexAuth startup failure' in text):raise RuntimeError('ApexTab failed to enable')
        if 'Done (' in text and pid() is not None and (not check_tab or 'ApexAuth включён, сайт:' in text):return
    raise RuntimeError('Server startup timed out')
def configure():
    path=SERVER/'plugins/ApexAuth/config.yml';lines=path.read_text().splitlines(True);inside=False;seen=set();out=[]
    values={'session-minutes':'7200','session-bind-ip':'true','timeout-seconds':'300'}
    for line in lines:
        if line.startswith('auth:'):inside=True
        elif line and not line[0].isspace() and not line.startswith('#'):inside=False
        found=re.match(r'^(  )(session-minutes|session-bind-ip|timeout-seconds):',line) if inside else None
        if found:seen.add(found.group(2));line='  '+found.group(2)+': '+values[found.group(2)]+'\n'
        out.append(line)
    assert seen==set(values),'Auth settings absent; refusing a partial configuration change'
    path.write_text(''.join(out))

def preflight():
    raw=(SERVER/'plugins/ApexAuth/config.yml').read_text();api=raw.split('api:',1)[1].split('\nauth:',1)[0]
    def value(key):
        match=re.search(r'^  '+key+r':\s*[\"\']?([^\"\'\n]+)',api,re.M)
        return match.group(1).strip() if match else ''
    url=value('url').rstrip('/');key=value('server-key');proxy=value('proxy')
    assert url.startswith('https://') and key
    handlers=[]
    if proxy:handlers.append(urllib.request.ProxyHandler({'https':'http://'+proxy}))
    opener=urllib.request.build_opener(*handlers)
    request=urllib.request.Request(url+'/api/minecraft/auth/browser/start',data=b'{}',headers={'X-Minecraft-Server-Key':key,'Content-Type':'application/json','Accept':'application/json'})
    try:opener.open(request,timeout=20);raise AssertionError('Expected validation failure for empty request')
    except urllib.error.HTTPError as error:assert error.code==422,'Website device-login endpoint unavailable: '+str(error.code)
    print('BROWSER_AUTH_API_PREFLIGHT_PASS',flush=True)

with pathlib.Path('/opt/minecraft/ci/lock').open('a') as lock:
    fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    manifest=json.loads((STAGE/'manifest.json').read_text())
    for name in TARGETS:assert hashlib.sha256((STAGE/name).read_bytes()).hexdigest()==manifest[name],name
    original=json.loads((STAGE/'original.json').read_text())
    for name,digest in original.items():assert hashlib.sha256((SERVER/name).read_bytes()).hexdigest()==digest,'Config changed: '+name
    backup=pathlib.Path('/opt/minecraft/backups')/('apex-browser-login-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S'))
    backup.mkdir(mode=0o700)
    for name in TARGETS.values():
        path=SERVER/name
        if path.exists():
            target=backup/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(path,target)
    shutil.copy2(SERVER/'logs/latest.log',backup/'console-before.log')
    shutil.copytree(SERVER/'plugins/ApexAuth',backup/'ApexAuth-config-and-sessions')
    (backup/'manifest.json').write_text(json.dumps(manifest))
    preflight()
    print('BACKUP '+str(backup),flush=True)
    stop()
    try:
        for name,target in TARGETS.items():shutil.copy2(STAGE/name,SERVER/target)
        configure()
        start()
        (backup/'APPLIED').write_text(datetime.datetime.now().isoformat())
        print('BROWSER_AUTH_APPLIED '+str(backup),flush=True)
    except Exception:
        stop()
        for name in TARGETS.values():
            previous=backup/name;target=SERVER/name
            if previous.exists():shutil.copy2(previous,target)
            elif target.exists():target.unlink()
        shutil.copy2(backup/'ApexAuth-config-and-sessions/config.yml',SERVER/'plugins/ApexAuth/config.yml')
        start(False)
        print('BROWSER_AUTH_ROLLED_BACK '+str(backup),flush=True)
        raise
