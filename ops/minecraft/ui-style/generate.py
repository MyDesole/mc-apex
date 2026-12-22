#!/usr/bin/env python3
"""Theme only: generate reviewed YAML from exact installed snapshots."""
import pathlib,re,yaml,json,hashlib
R=pathlib.Path(__file__).parent;T=R/'target';O=T/'release';O.mkdir(exist_ok=True)
def read(p):return yaml.safe_load(p.read_text())
def save(p,x):p.parent.mkdir(parents=True,exist_ok=True);p.write_text(yaml.safe_dump(x,allow_unicode=True,sort_keys=False,width=1000))
RULE='&8────────────────'
TITLE='&f&lAPEX &8┃ &d&l'
tab=read(T/'tab-before.yml')
tab['header-footer']['designs']['default']={'header':['','&f&lA P E X &8┃ &d&lNETWORK','&7ДУЭЛИ &8• &7BEDWARS &8• &7BRIDGE','','&7Онлайн &f&l%online% &8┃ &7Пинг &f%ping% &7мс','&8──────────────────',''],'footer':['','&8──────────────────','&d&lapexpvp.pro &8┃ &fmc-apex.ru','&7Тир-тесты &8• &7Кланы &8• &7Рейтинг','']}
save(O/'tab-config.yml',tab)
# Existing data tokens and provider families are retained. Color only follows semantic role.
def alley_line(s):
 if s=='{sidebar}':return s
 if s.startswith('&6&l│ '):
  body=s[len('&6&l│ '):]
  if body=='&6{opponent}':return '&7Соперник: &f{opponent}'
  body=re.sub(r'^&f','&7',body)
  body=body.replace('&6','&f').replace('&e','&f').replace('&a','&f').replace('&c','&d')
  body=body.replace('Длительность:','Время:').replace('Твоя команда:','Твои:').replace('Их команда:','Соперники:').replace('Серия убийств:','Серия:')
  return body
 s=s.replace('&6&l','&d&l').replace('&6','&f').replace('&e','&f').replace('&a','&f').replace('&c','&d')
 s=s.replace('Осталось прячущихся:','Прячутся:').replace('Осталось искателей:','Ищут:').replace('Искатели выйдут через:','До поиска:').replace('Осталось времени:','Осталось:')
 return s
alley=read(T/'alley-before.yml');sb=alley['scoreboard'];sb['sidebar-format']=RULE
sb['title']={'text':TITLE+'DUELS','animated':False,'ticks':20,'animation':[TITLE+'DUELS']}
sb['footer-addition']=['','&dmc-apex.ru']
def rec(v):
 if isinstance(v,dict):return {k:rec(x) for k,x in v.items()}
 if isinstance(v,list):
  out=[alley_line(s) for s in v]
  # Music is optional lobby metadata, not useful in full tournament boards.
  if len(out)>10:out=[x for x in out if x!='{music}']
  while len(out)>13:
   if '' in out:out.remove('')
   else:raise ValueError('Too many gameplay lines')
  return out
 return v
sb['lines']=rec(sb['lines'])
alley['ffa-combat-tag']=[alley_line(s) for s in alley.get('ffa-combat-tag',[])]
alley['boxing-hit-difference']={'positive-difference':'&f(+{difference})','negative-difference':'&d(-{difference})','no-difference':'&7(0)'}
alley['boxing-combo-display']={'positive-combo':'&f&l{combo}x','negative-combo':'&d{combo}x','no-combo':'&7Нет комбо'}
save(O/'alley-scoreboard.yml',alley)
# BedWars: apply the same chrome in every installed language and every arena-group override.
# Retain ALL {team} rows and gameplay data. Drop decorative padding before any data.
def bw_line(s):
 s=s.replace('&6','&d').replace('&e','&d').replace('&b','&f').replace('&a','&f')
 if '{nextEvent}' in s:s='&d{nextEvent} &8· &f{time}'
 if '{serverIp}' in s:return '&dmc-apex.ru'
 if s.startswith('&o&7Spectating'):s=s.replace('&o&7Spectating','&dНаблюдение:' if ru else '&dSpectating:')
 if ru:s=s.replace('Всего убйиств:','Убийств:').replace('Финальных убийств:','Финалы:').replace('Кроватей уничтожено:','Кровати:').replace('Ваш уровень:','Уровень:')
 # Gray labels and white values, retain existing inline condition placeholders.
 if ':' in s and s.startswith('&f'):s='&7'+s[2:];s=s.replace(': &d',': &f')
 return s
files=[]
for src in sorted((T/'lang-before').glob('messages_*.yml')):
 ru=src.name=='messages_ru.yml';d=read(src)
 def board(v):
  if isinstance(v,dict):return {k:board(x) for k,x in v.items()}
  if not isinstance(v,list):return v
  out=[TITLE+'BEDWARS',RULE]+[bw_line(s) for s in v[1:] if '{date}' not in s and '{version}' not in s]
  while len(out)>16:
   if '' in out:out.remove('')
   else:raise ValueError((src.name,'BedWars > 15 rows',out))
  assert out.count('{team}')==v.count('{team}')
  return out
 d['sidebar']=board(d['sidebar'])
 d['format-sb-team-generic']='{TeamColor}{TeamLetter}&f {TeamName} &8» &f{TeamStatus}'
 d['format-sb-team-alive']='&f&l✓';d['format-sb-bed-destroyed']='&d{remainingPlayers}';d['format-sb-team-eliminated']='&8✘'
 d['format-sb-you']='&d (ты)' if ru else bw_line(d.get('format-sb-you','&d You'))
 save(O/'languages'/src.name,d);files.append(src.name)
print('Generated TAB, all Alley layouts and',len(files),'BedWars languages')
