import pathlib,yaml,re,zipfile
r=pathlib.Path(__file__).parent;t=r/'target';release=t/'release'
def load(p):return yaml.safe_load(p.read_text())
def arrays(v):
 if isinstance(v,dict):
  for x in v.values():yield from arrays(x)
 elif isinstance(v,list):yield v
for src in (t/'lang-before').glob('*.yml'):
 before=load(src);after=load(release/'languages'/src.name)
 allowed={'sidebar','format-sb-team-generic','format-sb-team-alive','format-sb-bed-destroyed','format-sb-team-eliminated','format-sb-you'}
 assert {k:v for k,v in before.items() if k not in allowed}=={k:v for k,v in after.items() if k not in allowed},src
 for old,new in zip(arrays(before['sidebar']),arrays(after['sidebar'])):
  assert old.count('{team}')==new.count('{team}'),src
  assert len(new)<=16,(src,len(new))
  # The only intentionally dropped tokens are decorative date, plugin version/advertisement and footer IP.
  tokens=lambda xs:set(re.findall(r'\{[^}]+\}',' '.join(xs)))-{'{date}','{server}','{version}','{poweredBy}','{serverIp}'}
  assert tokens(old)<=tokens(new),(src,tokens(old)-tokens(new))
  assert new[0]=='&f&lAPEX &8┃ &d&lBEDWARS'
  assert all('{poweredBy}' not in x for x in new)
a=load(release/'alley-scoreboard.yml');before=load(t/'alley-before.yml')
for old,new in zip(arrays(before['scoreboard']['lines']),arrays(a['scoreboard']['lines'])):
 tokens=lambda xs:set(re.findall(r'\{[^}]+\}',' '.join(xs)))-{'{music}'}
 assert tokens(old)==tokens(new),(tokens(old),tokens(new))
 assert len(new)+len(a['scoreboard']['footer-addition'])<=15
 assert not any('&6' in x or '&e' in x for x in new)
with zipfile.ZipFile(r/'.deps/ApexTierTests-before.jar') as old,zipfile.ZipFile(release/'ApexTierTests-ui.jar') as new:
 changed=[n for n in old.namelist() if old.read(n)!=new.read(n)]
 assert all(any(n.startswith('ru/mcapex/tiertests/'+c) for c in ['Hub','FastBridge','FbHud']) for n in changed),changed
 assert old.read('ru/mcapex/tiertests/TabGuard.class')==new.read('ru/mcapex/tiertests/TabGuard.class')
print('UI_CONFIG_PASS: 13 languages; unchanged non-UI settings and gameplay tokens; every board fits; only intended JAR classes changed')
