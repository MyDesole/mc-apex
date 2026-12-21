#!/usr/bin/env python3
"""Install reviewed TAB assets on the existing server using a graceful restart."""
import datetime,fcntl,hashlib,json,os,pathlib,shutil,subprocess,time
SERVER=pathlib.Path('/opt/minecraft/server')
STAGE=pathlib.Path('/opt/minecraft/updates/apex-gemrush-tactical-classes-20261211')
TARGETS=json.loads((STAGE/'targets.json').read_text())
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
        if check_tab and ('Error occurred while enabling ApexTab' in text or 'Cannot bind TAB integration' in text):raise RuntimeError('ApexTab failed to enable')
        if any(x in text for x in ['Error occurred while enabling ApexTierTests','Error occurred while enabling BedWars1058','Error occurred while enabling Alley','InvalidConfigurationException','Error occurred while enabling ApexRift','Rift disabled safely:']):raise RuntimeError('UI provider failed during startup')
        if 'Done (' in text and (not check_tab or '12 heroes, queues 1v1/2v2/3v3' in text) and pid() is not None and (not check_tab or 'TAB integration ready:' in text):return
    raise RuntimeError('Server startup timed out')
with pathlib.Path('/opt/minecraft/ci/lock').open('a') as lock:
    fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    manifest=json.loads((STAGE/'manifest.json').read_text())
    for name in TARGETS:assert hashlib.sha256((STAGE/name).read_bytes()).hexdigest()==manifest[name],name
    original=json.loads((STAGE/'original.json').read_text())
    for name,digest in original.items():assert hashlib.sha256((SERVER/name).read_bytes()).hexdigest()==digest,'Config changed: '+name
    backup=pathlib.Path('/opt/minecraft/backups')/('apex-gemrush-tactical-classes-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S'))
    backup.mkdir(mode=0o700)
    for name in TARGETS.values():
        path=SERVER/name
        if path.exists():
            target=backup/name;target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(path,target)
    shutil.copy2(SERVER/'logs/latest.log',backup/'console-before.log')
    (backup/'manifest.json').write_text(json.dumps(manifest))
    print('BACKUP '+str(backup),flush=True)
    stop()
    for folder in ['apex_rift','plugins/ApexRift']:
        source=SERVER/folder
        if source.exists():shutil.copytree(source,backup/'mode-state'/folder)
    try:
        for name,target in TARGETS.items():shutil.copy2(STAGE/name,SERVER/target)
        start()
        (backup/'APPLIED').write_text(datetime.datetime.now().isoformat())
        print('GEMRUSH_TACTICAL_CLASSES_APPLIED '+str(backup),flush=True)
    except Exception:
        stop()
        for name in TARGETS.values():
            previous=backup/name;target=SERVER/name
            if previous.exists():shutil.copy2(previous,target)
            elif target.exists():target.unlink()
        start(False)
        print('GEMRUSH_TACTICAL_CLASSES_ROLLED_BACK '+str(backup),flush=True)
        raise
