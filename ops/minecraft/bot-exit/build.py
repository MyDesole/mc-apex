from pathlib import Path
import struct,zipfile
r=Path(__file__).resolve().parent
def patch(raw):
 d=bytearray(raw);pos=10;cp={};i=1
 while i<struct.unpack_from('>H',d,8)[0]:
  tag=d[pos];pos+=1
  if tag==1:
   n=struct.unpack_from('>H',d,pos)[0];pos+=2;cp[i]=bytes(d[pos:pos+n]).decode('utf-8',errors='replace');pos+=n
  elif tag in (3,4,9,10,11,12,17,18):pos+=4
  elif tag in (5,6):pos+=8;i+=1
  elif tag in (7,8,16,19,20):pos+=2
  elif tag==15:pos+=3
  else:raise ValueError(tag)
  i+=1
 pos+=6
 n=struct.unpack_from('>H',d,pos)[0];pos+=2+2*n
 def members(pos,methods):
  count=struct.unpack_from('>H',d,pos)[0];pos+=2;changed=0
  for _ in range(count):
   flags,name,desc,attrs=struct.unpack_from('>HHHH',d,pos)
   if methods and cp[name]=='toDuels' and cp[desc]=='(Lorg/bukkit/entity/Player;)V':
    assert flags&2,'Expected private method'
    struct.pack_into('>H',d,pos,flags&~2);changed+=1
   pos+=8
   for _ in range(attrs):
    length=struct.unpack_from('>I',d,pos+2)[0];pos+=6+length
  return pos,changed
 pos,_=members(pos,False);pos,changed=members(pos,True)
 assert changed==1
 assert sum(a!=b for a,b in zip(raw,d))==1,'Only access modifier may change'
 return bytes(d)
with zipfile.ZipFile(r/'.deps/ApexTierTests-before.jar') as src,zipfile.ZipFile(r/'target/ApexTierTests.jar','w',zipfile.ZIP_DEFLATED) as dst:
 for entry in src.infolist():
  raw=src.read(entry.filename)
  if entry.filename=='ru/mcapex/tiertests/Hub.class':raw=patch(raw)
  dst.writestr(entry,raw)
print('EXIT_PATCH_PASS: one method access flag changed; all bytecode and other files preserved')
