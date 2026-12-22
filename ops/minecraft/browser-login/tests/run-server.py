"""Native WindSpigot 1.8 login tests, using a local HTTPS API and disposable accounts."""
import pathlib,subprocess,shutil,zipfile,socket,struct,threading,time,ssl,http.server,json,os
root=pathlib.Path('/home/nikita/dev/apex/minecraft-plugin');jdk=pathlib.Path('/home/nikita/dev/tools/jdk/17/bin')
server=root.parent/'ops/minecraft/browser-login/target/test-server';server.mkdir(parents=True,exist_ok=True)
plugins=server/'plugins';plugins.mkdir(exist_ok=True)
shutil.copy2(root.parent/'minecraft-tab-plugin/.deps/Spigot.jar',server/'server.jar')
shutil.copy2(root.parent/'ops/minecraft/browser-login/target/ApexAuth.jar',plugins/'ApexAuth.jar')
classes=root/'target/login-probe';classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac'),'--release','17','-cp',str(server/'server.jar')+':'+str(plugins/'ApexAuth.jar'),'-d',str(classes),str(root.parent/'ops/minecraft/browser-login/tests/LoginProbe.java')],check=True)
with zipfile.ZipFile(plugins/'LoginProbe.jar','w') as z:
 z.writestr('plugin.yml','name: LoginProbe\nversion: test\nmain: ru.mcapex.auth.tests.LoginProbe\ndepend: [ApexAuth]\ncommands:\n  leave:\n    aliases: [l]\n')
 for p in classes.rglob('*.class'):z.write(p,str(p.relative_to(classes)))
cert=server/'cert.pem';key=server/'key.pem';store=server/'truststore.p12'
if not cert.exists():
 subprocess.run(['openssl','req','-x509','-newkey','rsa:2048','-nodes','-keyout',str(key),'-out',str(cert),'-days','2','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost'],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 subprocess.run([str(jdk/'keytool'),'-importcert','-noprompt','-alias','local-api','-file',str(cert),'-keystore',str(store),'-storepass','local-test-only'],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
requests=[]
browser_requests={}; browser_approved=set()
GOOD='OnlyLocalDummySecret-9387';BAD='OnlyLocalWrongSecret-5492'
class Api(http.server.BaseHTTPRequestHandler):
 def log_message(self,*args):pass
 def do_POST(self):
  body=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
  status=200
  if self.headers.get('X-Minecraft-Server-Key')!='local-test-key':status=403;result={}
  elif self.path.endswith('/nickname/resolve'):result={'claimed':True,'account_username':body['nickname'],'auth_revision':'test-revision'}
  elif self.path.endswith('/auth/browser/start'):
   name=body['nickname'];token=(name.encode().hex()+'0'*64)[:64];browser_requests[token]={'name':name,'used':False};result={'url':'https://localhost/minecraft-login#'+token,'poll_token':token,'code':'654321'}
  elif self.path.endswith('/auth/browser/cancel'):
   item=browser_requests.get(body['poll_token']);result={'status':'cancelled'}
   if item:item['used']=True
  elif self.path.endswith('/auth/browser/poll'):
   item=browser_requests.get(body['poll_token']);result={'status':'pending'}
   if not item or item['used']:result={'status':'expired'}
   elif item['name'] in browser_approved:
    item['used']=True;result={'status':'approved','player':{'username':item['name'],'tier':'C','auth_revision':'test-revision'}}
  elif self.path.endswith('/auth/login'):
   requests.append((body['nickname'],body['password']))
   ok=body['password']==GOOD;status=200 if ok else 401
   result={'ok':ok,'reason':None if ok else 'wrong_password','attempts_left':4,'retry_after':0,'player':{'username':body['nickname'],'tier':'C','auth_revision':'test-revision'}}
  else:status=404;result={}
  data=json.dumps(result).encode();self.send_response(status);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(data)));self.end_headers();self.wfile.write(data)
httpd=http.server.ThreadingHTTPServer(('127.0.0.1',25596),Api);ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key);httpd.socket=ctx.wrap_socket(httpd.socket,server_side=True)
threading.Thread(target=httpd.serve_forever,daemon=True).start()
(plugins/'ApexAuth').mkdir(exist_ok=True)
(plugins/'ApexAuth/config.yml').write_text('''api:
  url: "https://localhost:25596"
  server-key: "local-test-key"
auth:
  timeout-seconds: 120
  spawn-on-join: true
  hide-unauthenticated: false
  session-minutes: 7200
  op-bypass: false
''')
(plugins/'ApexAuth/sessions.yml').unlink(missing_ok=True)
(server/'eula.txt').write_text('eula=true\n')
(server/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25597\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=20\n')
def vi(n):
 out=bytearray()
 while True:
  b=n&127;n>>=7;out.append(b|(128 if n else 0))
  if not n:return bytes(out)
def string(v):b=v.encode();return vi(len(b))+b
def readvi(s):
 out=0
 for i in range(5):
  b=s.recv(1)
  if not b:raise EOFError()
  out|=(b[0]&127)<<(7*i)
  if b[0]<128:return out
 raise ValueError('varint')
class Client:
 def __init__(self,name):
  self.name=name;self.s=socket.create_connection(('127.0.0.1',25597),timeout=10);self.s.settimeout(1);self.messages=[];self.positions=[];self.playing=False;self.closed=False;self.lock=threading.Lock()
  self.send(b'\x00'+vi(47)+string('localhost')+struct.pack('>H',25597)+vi(2));self.send(b'\x00'+string(name))
  threading.Thread(target=self.read,daemon=True).start()
 def send(self,b):
  with self.lock:self.s.sendall(vi(len(b))+b)
 def chat(self,value):self.send(b'\x01'+string(value))
 def read(self):
  try:
   while not self.closed:
    try:n=readvi(self.s)
    except socket.timeout:continue
    body=b''
    while len(body)<n:
     chunk=self.s.recv(n-len(body))
     if not chunk:raise EOFError()
     body+=chunk
    if not self.playing and body[0]==2:self.playing=True
    elif self.playing and body[0]==0:self.send(body)
    elif self.playing and body[0]==8:
     pos=list(struct.unpack('>dddffB',body[1:34]));old=self.positions[-1] if self.positions else (0,0,0,0,0,0)
     for i in range(5):
      if pos[5] & (1<<i):pos[i]+=old[i]
     self.positions.append(tuple(pos))
     self.send(b'\x06'+struct.pack('>dddff?',*pos[:5],True))
    elif self.playing and body[0]==2:self.messages.append(body.decode(errors='replace'))
  except (OSError,EOFError):pass
 def wait(self,test,label,timeout=20):
  start=time.time()
  while time.time()-start<timeout:
   if test():return
   time.sleep(.05)
  raise AssertionError(self.name+': '+label)
 def close(self):self.closed=True;self.s.close()
log=server/'test-console.log';f=log.open('w')
p=subprocess.Popen([str(jdk/'java'),'-Xms256M','-Xmx1200M','-Dfile.encoding=UTF-8','-Djavax.net.ssl.trustStore='+str(store),'-Djavax.net.ssl.trustStorePassword=local-test-only','-jar','server.jar','nogui'],cwd=server,stdin=subprocess.PIPE,stdout=f,stderr=subprocess.STDOUT,text=True)
clients=[]
try:
 for _ in range(240):
  text=log.read_text(errors='replace')
  if p.poll() is not None:raise AssertionError('Server exited')
  if 'Done (' in text:break
  time.sleep(.5)
 else:raise AssertionError('Startup timeout')
 for name,command in [('AuthShort','/l '),('AuthFull','/login '),('AuthSpace','/apexauth:login '),('AuthChat','/login ')]:
  c=Client(name);clients.append(c);c.wait(lambda:bool(c.positions),'spawn packet');c.wait(lambda:any('654321' in m for m in c.messages),'browser prompt')
  x,y,z,*_=c.positions[-1]
  c.send(b'\x05'+struct.pack('>ff?',137,-11,True));time.sleep(.1)
  before=len(c.positions)
  c.send(b'\x06'+struct.pack('>dddff?',x+1,y,z,227,17,True))
  c.wait(lambda:len(c.positions)>before,'frozen movement correction')
  correction=c.positions[-1]
  assert abs(correction[0]-x)<.01 and abs(correction[3]-227)<.01 and abs(correction[4]-17)<.01,(name,correction)
  # The pending /l must not run the actual /leave alias.
  c.chat('/leave');time.sleep(.1);assert not any('AUTH_LEAVE_OK' in m for m in c.messages)
  if name=='AuthFull':
   c.chat(command+BAD);c.wait(lambda:any('Неверный пароль' in m for m in c.messages),'wrong password rejected')
  if name=='AuthChat':
   c.chat(GOOD);time.sleep(.4)
   assert not any(n==name for n,pw in requests),'chat must remain blocked before authentication'
  before=len(c.positions);c.chat(command+GOOD)
  c.wait(lambda:any('Вход выполнен' in m for m in c.messages),'successful login');time.sleep(.3)
  assert all(abs(pos[3]-227)<.01 and abs(pos[4]-17)<.01 for pos in c.positions[before:]),'login rotated view'
  c.chat('/l');c.wait(lambda:any('AUTH_LEAVE_OK' in m for m in c.messages),'authenticated /l reaches leave')
  c.chat('/login '+BAD);time.sleep(.1)
 c=Client('AuthBrowser');clients.append(c)
 c.wait(lambda:any('654321' in m for m in c.messages),'browser approval code')
 c.wait(lambda:any('minecraft-login#' in m for m in c.messages),'clickable browser URL')
 assert not any('Вход выполнен' in m for m in c.messages),'must wait for explicit website approval'
 browser_approved.add('AuthBrowser')
 c.wait(lambda:any('Вход выполнен' in m for m in c.messages),'browser confirmation authenticates without password')
 c.chat('/l');c.wait(lambda:any('AUTH_LEAVE_OK' in m for m in c.messages),'browser-authorized client can leave')
 assert not any(name=='AuthBrowser' for name,pw in requests),'browser login must not send a password'
 c.close();time.sleep(.4);c=Client('AuthBrowser');clients.append(c)
 c.wait(lambda:any('С возвращением' in m for m in c.messages),'five-day remembered browser login restores')
 assert not any('minecraft-login#' in m for m in c.messages),'restored login must not request another approval'
 c.chat('/l');c.wait(lambda:any('AUTH_LEAVE_OK' in m for m in c.messages),'restored login session checks')
 assert 'AUTH_SESSION_STORE_PASS' in log.read_text(errors='replace')
 print('AUTH_BROWSER_NATIVE_PASS: clickable URL/code, waits for approval, password-free login and normal commands')
 assert len([r for r in requests if r[1]==GOOD])==4
 assert len([r for r in requests if r[1]==BAD])==1,'authenticated login must not send passwords'
 text=log.read_text(errors='replace')
 assert GOOD not in text and BAD not in text,'password leaked to console'
 assert 'Error occurred while enabling ApexAuth' not in text
 print('AUTH_LOGIN_SERVER_PASS: 4 clients, mixed movement preserves view, /login + /l + namespaced login, chat remains blocked, wrong password, leave alias, no password in logs')
finally:
 for c in clients:c.close()
 if p.poll() is None:
  p.stdin.write('stop\n');p.stdin.flush()
  try:p.wait(timeout=30)
  except subprocess.TimeoutExpired:p.terminate();p.wait(timeout=10)
 f.close();httpd.shutdown();httpd.server_close()
