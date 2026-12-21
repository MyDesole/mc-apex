import gzip,struct,pathlib,json,math,collections,statistics,datetime
ROOT=pathlib.Path(__file__).resolve().parent

def load(path):
 raw=gzip.decompress(path.read_bytes());at=0
 def read(fmt):
  nonlocal at
  result=struct.unpack_from(fmt,raw,at);at+=struct.calcsize(fmt);return result[0] if len(result)==1 else result
 def utf():
  nonlocal at
  n=read('>H');s=raw[at:at+n].decode('utf-8',errors='replace');at+=n;return s
 version=read('>i');started=read('>q');nick=utf();uid=read('>qq');kit,level,scorep,scoreb=read('>iiii');label=utf();n=read('>i')
 if not 0<=n<=6000:raise ValueError(n)
 frames=list(struct.iter_unpack('>17f',raw[at:at+n*68]));return dict(file=str(path.relative_to(ROOT)),started=started,nick=nick,kit=kit,level=level,scorep=scorep,scoreb=scoreb,frames=frames)

def angle(a):return (a+180)%360-180

def analyze(records):
 stats=[collections.defaultdict(list),collections.defaultdict(list)];events=[collections.Counter(),collections.Counter()];examples=[];validfiles=0
 for rec in records:
  fs=rec['frames'];runs=[0,0];signs=[0,0];lastdamage=[-100,-100];used=False
  for i in range(1,len(fs)-15):
   a,b=fs[i-1],fs[i]
   if a[16]!=b[16] or min(a[14:16]+b[14:16])<=0:continue
   distance=math.hypot(b[7]-b[0],b[9]-b[2]);step=max(math.hypot(b[0]-a[0],b[2]-a[2]),math.hypot(b[7]-a[7],b[9]-a[9]))
   if step>1.3 or not 1<distance<16:continue
   used=True
   for side in range(2):
    k=side*7;o=(1-side)*7;dx=b[k]-a[k];dz=b[k+2]-a[k+2];speed=math.hypot(dx,dz);s=stats[side];e=events[side]
    if speed>.035 and speed<.8:
     toward=math.atan2(-(b[o]-b[k]),b[o+2]-b[k+2])*180/math.pi
     move=math.atan2(-dx,dz)*180/math.pi;rel=angle(move-b[k+3]);err=min(abs(angle(rel-j*45)) for j in range(-4,5))
     s['moving_speed'].append(speed);s['yaw_step'].append(abs(angle(b[k+3]-a[k+3])));s['keyboard_angle_error'].append(err)
     e['moving']+=1;e['sprinting']+=bool(int(b[k+5])&2);e['looking_away']+=abs(angle(b[k+3]-toward))>75;e['yaw_still']+=abs(angle(b[k+3]-a[k+3]))<.1
     if 2<distance<5:
      lateral=math.sin(math.radians(angle(move-toward)));sign=1 if lateral>.35 else -1 if lateral<-.35 else 0
      if sign and sign==signs[side]:runs[side]+=1
      elif sign:
       if runs[side]>=3:s['strafe_run_ticks'].append(runs[side])
       signs[side]=sign;runs[side]=1
      else:
       if runs[side]>=3:s['strafe_run_ticks'].append(runs[side])
       signs[side]=0;runs[side]=0
    # Find genuine damage, excluding round resets, big jumps and deaths.
    if b[14+side]<a[14+side]-.4:
     e['damage']+=1
     if i-lastdamage[side]<=22:
      e['combo_received']+=1
      c=fs[i+12]
      if c[16]==b[16] and c[14+side]>0:
       laterdist=math.hypot(c[7]-c[0],c[9]-c[2]);away=laterdist-distance
       s['distance_change_after_combo'].append(away)
       yaw=abs(angle(c[k+3]-b[k+3]));s['turn_after_combo'].append(yaw)
       if away>.8:e['combo_reset']+=1
     lastdamage[side]=i
    hand=int(b[k+6]);oldhand=int(a[k+6])
    if hand in (322,373) and hand!=oldhand:
     e['heal_switch']+=1;s['heal_switch_distance'].append(distance)
    if oldhand==346 and hand in (267,276,268,272,283):
     e['rod_sword']+=1
     for ahead in range(1,13):
      c=fs[i+ahead]
      if c[16]!=b[16]:break
      if c[15-side]<b[15-side]-.4:
       e['rod_sword_hit']+=1
       if side==0 and len(examples)<12:examples.append({'file':rec['file'],'tick':i,'nick':rec['nick'],'level':rec['level'],'pattern':'rod -> sword -> hit','seconds':round(i/20,1)})
       break
  validfiles+=used
 def summarize(v):
  v=sorted(v)
  return {'n':len(v),'median':round(statistics.median(v),3),'p25':round(v[len(v)//4],3),'p75':round(v[len(v)*3//4],3),'p90':round(v[int((len(v)-1)*.9)],3)} if v else None
 return {'eligible_files':validfiles,'actors':{name:{'events':dict(events[i]),'distributions':{key:summarize(value) for key,value in stats[i].items()}} for i,name in enumerate(['players','bots'])},'examples':examples}
records=[];errors=[];seen=set()
for path in sorted((ROOT/'target/botreplays').rglob('*.bin')):
 try:
  rec=load(path);key=(rec['started'],rec['nick'])
  if key not in seen:records.append(rec);seen.add(key)
 except Exception as e:errors.append([str(path),str(e)])
summary={'files':len(records),'players':len(set(x['nick'] for x in records)),'total_recorded_hours':round(sum(len(x['frames']) for x in records)/20/3600,2),'levels':dict(collections.Counter(x['level'] for x in records)),'date_from_utc':datetime.datetime.fromtimestamp(min(x['started'] for x in records)/1000,datetime.timezone.utc).isoformat(),'date_to_utc':datetime.datetime.fromtimestamp(max(x['started'] for x in records)/1000,datetime.timezone.utc).isoformat(),'errors':errors}
summary['all']=analyze(records);summary['strong']=analyze([x for x in records if x['level']>=3]);recent=[x for x in records if x['started']>=max(r['started'] for r in records)-72*3600*1000];summary['recent_count']=len(recent);summary['recent_players']=len(set(x['nick'] for x in recent));summary['recent']=analyze(recent);
(ROOT/'target/replay-analysis.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2))
print(json.dumps({k:v for k,v in summary.items() if k not in ('all','strong','recent')},ensure_ascii=False))
for group in ('all','strong','recent'):
 print(group, json.dumps({k:v for k,v in summary[group].items() if k!='examples'},ensure_ascii=False))
