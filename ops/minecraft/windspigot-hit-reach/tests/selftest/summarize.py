"""Summarize only actual attack invocations, health changes and client velocity packets."""
import json,pathlib,re,sys
root=pathlib.Path(sys.argv[1])
rows=[json.loads(s) for s in (root/'results.jsonl').read_text().splitlines()]
text=(root/'network.log').read_text()
parts=re.split(r'NETWORK_READY ([0-9]+)/([0-9]+) (\w+)',text)
out=[]
for i,row in enumerate(rows):
 a,v,scene,segment=parts[1+4*i:5+4*i]
 assert (int(a),int(v),scene)==(row['aPing'],row['vPing'],row['scene'])
 traces=[]
 for line in segment.splitlines():
  if 'ATTEMPT_TRACE ' not in line:continue
  fields=dict(re.findall(r'(\w+)=([^\s]+)',line))
  traces.append(fields)
 unchanged=[t for t in traces if float(t['healthAfter'])==float(t['healthBefore'])]
 immune=[t for t in unchanged if int(t['noDamageTicks'])>10 and float(t['lastDamage'])>=1]
 snaps=row['snapshots']
 effective=(len(snaps)-1)*1000/(snaps[-1]['ms']-snaps[0]['ms']) if len(snaps)>1 else 0
 out.append({
  'rtt':[row['aPing'],row['vPing']],'scene':scene,'requestedCps':row['cps'],
  'measuredCps':round(effective,2),'sentAttacks':row['attempts'],
  'enteredAttackMethod':len(traces),'damageEvents':row['damage'],
  'victimVelocityPackets':row['velocity'],'unchangedHealth':len(unchanged),
  'unchangedInsideHurtCooldown':len(immune),
  'unchangedInsideSpawnProtection':sum(int(t.get('spawnProtectionTicks','0'))>0 for t in unchanged),
  'scriptedStalls':segment.count('SCRIPTED_TICK_STALL'),
  'maxObservedClientEntityLagBlocks':round(max(abs(x['targetSentZ']-x['targetClientZ']) for x in snaps),3)
 })
(root/'summary.json').write_text(json.dumps(out,indent=2))
for r in out:print(json.dumps(r))
