import os,pathlib,socket,struct,subprocess,threading,time,sys,shutil
ROOT=pathlib.Path(sys.argv[1]).resolve()
ROOT.mkdir(parents=True,exist_ok=True)
def varint(v):
 b=bytearray()
 while True:
  p=v&127;v>>=7;b.append(p|(128 if v else 0))
  if not v:return bytes(b)
def string(s):
 b=s.encode();return varint(len(b))+b
def send(s,data):s.sendall(varint(len(data))+data)
def readvar(s):
 value=0
 for i in range(5):
  b=s.recv(1)
  if not b:raise EOFError()
  value|=(b[0]&127)<<(7*i)
  if not b[0]&128:return value
 raise ValueError('varint')
camera_packets={}
title_packets={}
entity_ids={}
def decode_var(data,at=0):
 value=0
 for i in range(5):
  b=data[at+i];value|=(b&127)<<(7*i)
  if not b&128:return value
 raise ValueError("varint")

def client(name):
 try:
  s=socket.create_connection(('127.0.0.1',25595),timeout=10);s.settimeout(2)
  send(s,b'\x00'+varint(47)+string('localhost')+struct.pack('>H',25595)+varint(2))
  send(s,b'\x00'+string(name));playing=False
  while True:
   try:n=readvar(s)
   except socket.timeout:
    if playing:send(s,b'\x03\x01')
    continue
   data=bytearray()
   while len(data)<n:
    chunk=s.recv(n-len(data))
    if not chunk:raise EOFError()
    data.extend(chunk)
   if not playing and data[0]==2:
    playing=True
    pass
   elif playing and data[0]==0:send(s,bytes(data))
   elif playing and data[0]==1:entity_ids[name]=struct.unpack(">i",data[1:5])[0]
   elif playing and data[0]==0x43:camera_packets.setdefault(name,[]).append(decode_var(data,1))
   elif playing and data[0]==0x45 and data[1] in (0,1):
    length=decode_var(data,2)
    start=2+len(varint(length))
    title_packets.setdefault(name,[]).append((data[1],data[start:start+length].decode('utf-8')))
 except (EOFError,OSError):pass
log=(ROOT/'test-console.log').open('w')
java=shutil.which('java')
p=subprocess.Popen([java,'-Xms256M','-Xmx1024M','-Dfile.encoding=UTF-8','-jar','server.jar','nogui'],cwd=ROOT,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,text=True)
try:
 started=False
 for i in range(180):
  time.sleep(1)
  text=(ROOT/'test-console.log').read_text(errors='replace')
  if 'FB_TEST_FAIL' in text:raise RuntimeError('Integration test failed; see test-console.log')
  if not started and 'Done (' in text:
   started=True
   for name in ('FBTestOwner','FBTestOther'):threading.Thread(target=client,args=(name,),daemon=True).start()
  if 'FB_TEST_PASS' in text:
   time.sleep(0.3)
   packets=camera_packets.get('FBTestOwner',[])
   own=entity_ids.get('FBTestOwner')
   assert own is not None and any(n!=own for n in packets),('missing attach camera packet',packets,own)
   assert packets[-1]==own,('camera not reset after cleanup',packets,own)
   titles=title_packets.get('FBTestOwner',[])
   assert any(action==0 and "ВЫ ПРОШЛИ" in component for action,component in titles),"missing finish title"
   assert any(action==1 and " с" in component for action,component in titles),"missing finish time subtitle"
   print('TITLE_WIRE_PASS finish title and time verified on protocol 47 socket')
   print('CAMERA_WIRE_PASS attach + reset verified on protocol 47 socket:',packets)
   print(next(line for line in text.splitlines() if 'FB_TEST_PASS' in line));break
  if p.poll() is not None:raise RuntimeError('Test server exited early')
 else:raise RuntimeError('Test server timeout')
finally:
 if p.poll() is None:
  p.stdin.write('stop\n');p.stdin.flush()
  try:p.wait(timeout=40)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 log.close()
