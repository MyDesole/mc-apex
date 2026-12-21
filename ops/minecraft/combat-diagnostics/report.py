"""Read only the bounded diagnostic JSONL files. Tolerates a partial final line after a crash."""
import argparse,collections,json,time
from pathlib import Path
p=argparse.ArgumentParser()
p.add_argument('directory',type=Path)
p.add_argument('--player')
p.add_argument('--last-seconds',type=float,default=300)
p.add_argument('--limit',type=int,default=20)
args=p.parse_args()
since=time.time()*1000-max(0,args.last_seconds)*1000
attacks={}
stalls=[]
bad=0
for file in sorted(args.directory.glob('flight-*.jsonl')):
    with file.open(encoding='utf-8') as stream:
        for line in stream:
            try: row=json.loads(line)
            except (ValueError,UnicodeDecodeError):
                bad+=1
                continue
            if row.get('time_ms',0)<since: continue
            if row['type']=='attack_context': row=row['attack']
            if row['type']=='attack_result':
                names=[row.get('attacker',{}).get('name',''),row.get('victim',{}).get('name','')]
                if args.player and args.player.lower() not in [n.lower() for n in names]:continue
                attacks[(row['boot'],row['id'])]=row
            elif row['type'] in ('stall_stack','slow_tick','tick_window','outcome_totals'):
                stalls.append(row)
ordered=sorted(attacks.values(),key=lambda r:r['time_ms'])
out={
 'note':'Detailed rows are sampled. A missing row does not establish that an attack packet was lost.',
 'distinct_detailed_attacks':len(ordered),
 'outcomes':dict(collections.Counter(r['outcome'] for r in ordered)),
 'partial_or_invalid_lines':bad,
 'attacks':[{
  'id':r['id'],'time_ms':r['time_ms'],'tick':r['tick'],
  'attacker':r['attacker']['name'],'victim':r['victim']['name'],'world':r['world'],'outcome':r['outcome'],
  'ping_a':r['attacker']['ping_ms'],'ping_b':r['victim']['ping_ms'],'observed_cps':r.get('observed_attack_cps'),
  'packet_to_route_ms':r.get('packet_to_route_ms'),'route_on_tick_thread':r['route_on_tick_thread'],
  'tick_age_ms':r['tick_age_ms'],'last_tick_work_ms':r['last_tick_work_ms'],
  'server_victim_position':[r['victim'][k] for k in ('x','y','z')],
  'outbound_decoded_position':r.get('outbound_decoded_position'),
  'server_compensated_box':r.get('server_compensated_box'),
  'no_damage_ticks':r['victim']['no_damage_ticks'],
  'health_before':r['victim']['health'],'health_after':r['victim_after']['health'],
  'core_damage_results':r['core_damage_results'],'listener_changes':r['listener_changes']
 } for r in ordered[-max(1,args.limit):]],
 'recent_tick_evidence':stalls[-20:]
}
print(json.dumps(out,ensure_ascii=False,indent=2))
