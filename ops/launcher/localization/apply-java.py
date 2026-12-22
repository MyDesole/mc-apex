import pathlib,json,re
root=pathlib.Path(__file__).resolve().parents[3]
dictionary=json.loads((root/'launcher/resources/client/i18n/en.json').read_text());missing=set()
for p in (root/'minecraft-mod/forge-1.8.9/src/main/java/ru/mcapex/mod/forge').glob('*.java'):
 if p.name=='ApexI18n.java':continue
 text=p.read_text();edits=[];i=0
 while i<len(text):
  if text.startswith('//',i):
   end=text.find('\n',i);i=len(text) if end<0 else end+1;continue
  if text.startswith('/*',i):
   end=text.find('*/',i+2);i=len(text) if end<0 else end+2;continue
  if text[i] in ['"',"'"]:
   quote=text[i];start=i;i+=1
   while i<len(text):
    if text[i]=='\\':i+=2;continue
    if text[i]==quote:i+=1;break
    i+=1
   if quote!="\"":continue
   token=text[start:i]
   if not re.search('[А-Яа-яЁё]',token):continue
   try:value=json.loads(token)
   except:continue
   if value=='дуэл' or text[max(0,start-15):start].endswith('new KeyBinding('):continue
   if value.lstrip().startswith(('{','[')):
    try:
     if isinstance(json.loads(value),(dict,list)):continue
    except (ValueError,TypeError):pass
   if text[max(0,start-12):start].endswith('ApexI18n.tr('):continue
   if value not in dictionary:missing.add(value)
   edits.append((start,i,'ApexI18n.tr('+token+')'))
  else:i+=1
 for a,b,v in reversed(edits):text=text[:a]+v+text[b:]
 if edits:p.write_text(text)
pathlib.Path('/tmp/apex-java-i18n-missing.json').write_text(json.dumps(sorted(missing),ensure_ascii=False,indent=2));print('Missing Java translation keys:',len(missing))
