"""Overlay only the reviewed classes and display defaults onto the installed core."""
import pathlib, re, sys, zipfile
target = pathlib.Path(sys.argv[1])
classes = {str(p.relative_to(target/'classes')): p.read_bytes() for p in (target/'classes').rglob('*.class')}
def visible(text):
    text = text.replace('auto-update: true', 'auto-update: false')
    text = text.replace('Alley Practice', 'APEX Duels').replace('Alley Network', 'APEX')
    text = text.replace('Alley:', 'APEX Duels:').replace("Alley's", 'APEX Duels')
    return text
with zipfile.ZipFile(target/'core-patched.jar') as source, zipfile.ZipFile(target/'ApexDuels.jar', 'w') as out:
    for entry in source.infolist():
        name = entry.filename
        data = classes.pop(name, source.read(entry))
        if name == 'plugin.yml':
            s = data.decode()
            s = re.sub(r'^description:.*$', 'description: Дуэли и тренировки APEX.', s, flags=re.M)
            s = re.sub(r'^website:.*$', 'website: https://mc-apex.ru', s, flags=re.M)
            s = re.sub(r'^prefix:.*\n?', '', s, flags=re.M)
            data = (s + '\nprefix: ApexDuels\n').encode()
        elif name.endswith(('.yml', '.yaml')) and name.startswith(('messages/', 'providers/', 'settings')):
            data = visible(data.decode()).encode()
        out.writestr(entry, data)
    for name, data in classes.items():
        out.writestr(name, data)
print('Packaged ApexDuels.jar; internal dependency name and license notices preserved.')
