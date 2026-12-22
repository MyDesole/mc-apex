import pathlib,struct,zlib,collections,json
class NBT:
 def __init__(self,data):self.d=data;self.i=0
 def take(self,n):r=self.d[self.i:self.i+n];self.i+=n;return r
 def num(self,fmt):return struct.unpack('>'+fmt,self.take(struct.calcsize(fmt)))[0]
 def string(self):return self.take(self.num('H')).decode('utf8')
 def val(self,t):
  if t in range(1,7):return self.num({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
  if t==7:return self.take(self.num('i'))
  if t==8:return self.string()
  if t==9:
   kind=self.num('B');return [self.val(kind) for _ in range(self.num('i'))]
  if t==10:
   result={}
   while True:
    kind=self.num('B')
    if kind==0:return result
    name=self.string();result[name]=self.val(kind)
  if t in (11,12):return [self.num('i' if t==11 else 'q') for _ in range(self.num('i'))]
  raise ValueError(t)
 def root(self):t=self.num('B');self.string();return self.val(t)
blocks={}
for file in pathlib.Path(__file__).parent.joinpath('target/world-region').glob('*.mca'):
 raw=file.read_bytes()
 for n in range(1024):
  offset=int.from_bytes(raw[n*4:n*4+3],'big')*4096
  if not offset:continue
  length=int.from_bytes(raw[offset:offset+4],'big');payload=raw[offset+5:offset+4+length]
  data=NBT(zlib.decompress(payload)).root()['Level'];cx,cz=data['xPos'],data['zPos']
  for section in data.get('Sections',[]):
   b=section['Blocks'];meta=section['Data'];sy=section['Y']*16
   for j,kind in enumerate(b):
    if kind==0:continue
    x=cx*16+(j&15);z=cz*16+((j>>4)&15);y=sy+(j>>8)
    blocks[x,y,z]=(kind,(meta[j//2]>>(4*(j%2)))&15)
for a in range(3):
 for color in [11,14,3,10]:
  cells={p for p,v in blocks.items() if v==(159,color) and abs(p[0]-128*a)<26 and abs(p[2])<32 and 60<=p[1]<=75 and blocks.get((p[0],p[1]+1,p[2]),(0,0))[0]==0}
  groups=[]
  while cells:
   seed=cells.pop();todo=[seed];group=[seed]
   while todo:
    x,y,z=todo.pop()
    for dx,dz in [(1,0),(-1,0),(0,1),(0,-1)]:
     nxt=(x+dx,y,z+dz)
     if nxt in cells:cells.remove(nxt);todo.append(nxt);group.append(nxt)
   groups.append(group)
  print('ARENA',a,'COLOR',color,'GROUPS',[(len(g),tuple(min(p[n] for p in g) for n in range(3)),tuple(max(p[n] for p in g) for n in range(3))) for g in sorted(groups,key=len,reverse=True)[:12]])
pathlib.Path(__file__).parent.joinpath('target/map-blocks.json').write_text(json.dumps([[*p,*v] for p,v in blocks.items()]))
