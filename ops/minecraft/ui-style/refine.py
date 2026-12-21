#!/usr/bin/env python3
import pathlib,struct,zipfile,yaml,re,json,hashlib
R=pathlib.Path(__file__).parent;B=R/'target/refine-before';O=R/'target/refine-release';O.mkdir(exist_ok=True)
def tint(b):
 return b.replace('§6'.encode(),'§d'.encode()).replace('§e'.encode(),'§f'.encode()).replace(b'&6',b'&d').replace(b'&e',b'&f')
def patch_class(data):
 assert data[:4]==b'\xca\xfe\xba\xbe'
 out=bytearray(data);count=struct.unpack_from('>H',data,8)[0];p=10;i=1;changed=0
 sizes={3:4,4:4,5:8,6:8,7:2,8:2,9:4,10:4,11:4,12:4,15:3,16:2,17:4,18:4,19:2,20:2}
 while i<count:
  tag=data[p];p+=1
  if tag==1:
   n=struct.unpack_from('>H',data,p)[0];p+=2;new=tint(data[p:p+n]);assert len(new)==n
   if new!=data[p:p+n]:out[p:p+n]=new;changed+=1
   p+=n
  else:
   p+=sizes[tag]
   if tag in (5,6):i+=1
  i+=1
 assert bytes(out[p:])==data[p:] # Code, fields, access and method bodies are byte-for-byte identical.
 return bytes(out),changed
report={}
for name in ['ApexTierTests.jar','ApexAuth.jar','ApexSocial.jar']:
 hits={}
 with zipfile.ZipFile(B/name) as z,zipfile.ZipFile(O/name,'w',zipfile.ZIP_DEFLATED) as out:
  for entry in z.infolist():
   data=z.read(entry)
   if entry.filename.endswith('.class'):
    data,n=patch_class(data)
    if n:hits[entry.filename]=n
   out.writestr(entry,data)
 report[name]=hits
# Keep working sources consistent with the literal-only patch; no Java recompilation.
for folder in [R.parents[2]/'minecraft-tiertest-plugin/src/main/java',R.parents[2]/'minecraft-plugin/src/main/java']:
 for p in folder.rglob('*.java'):
  before=p.read_bytes();after=tint(before)
  if before!=after:p.write_bytes(after)
def transform(v):
 if isinstance(v,str):return tint(v.encode()).decode()
 if isinstance(v,list):return [transform(s) for s in v]
 if isinstance(v,dict):return {k:transform(x) for k,x in v.items()}
 return v
m=yaml.safe_load((B/'alley-messages.yml').read_text());m=transform(m)
# Join greeting as a small single block; URLs and handles unchanged.
for k,v in m.items():
 if isinstance(v,dict) and isinstance(v.get('message'),list) and any('Телеграм' in s for s in v['message']):
  v['message']=['','&f&lAPEX','&7Сайт &dmc-apex.ru &8· &7Telegram &d@apex_pvp','&7Discord &ddiscord.gg/VAd87gZMNG','']
(O/'alley-messages.yml').write_text(yaml.safe_dump(m,allow_unicode=True,sort_keys=False,width=1000))
t=yaml.safe_load((B/'tab.yml').read_text());t['header-footer']['designs']['default']={'header':['&f&lAPEX','&7Онлайн &f%online% &8· &7Пинг &d%ping% &7мс',''],'footer':['','&dmc-apex.ru']}
(O/'tab.yml').write_text(yaml.safe_dump(t,allow_unicode=True,sort_keys=False,width=1000))
(R.parents[2]/'minecraft-tab-plugin/config/config.yml').write_text((O/'tab.yml').read_text())
(R/'target/retint-report.json').write_text(json.dumps(report,indent=2))
print('Literal-only color changes:',{n:len(v) for n,v in report.items()})
