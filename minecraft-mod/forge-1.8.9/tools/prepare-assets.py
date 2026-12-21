from pathlib import Path
from io import BytesIO
import json,re,shutil,sys
from PIL import Image
from fontTools.ttLib import TTFont
import cairosvg
root=Path(__file__).resolve().parents[3]
out=root/'minecraft-mod/forge-1.8.9/src/main/resources/assets/apex'
(out/'textures/gui').mkdir(parents=True,exist_ok=True)
(out/'fonts').mkdir(exist_ok=True)
if '--icons-only' not in sys.argv:
 Image.open(root/'frontend/public/images/ranking/mountains-detailed.webp').save(out/'textures/gui/background.png',optimize=True)
 Image.open(root/'frontend/public/favicon-round.png').convert('RGBA').resize((128,128),Image.Resampling.LANCZOS).save(out/'textures/gui/logo.png')
 for weight,name in [(400,'regular'),(700,'bold')]:
  font=TTFont(root/f'frontend/node_modules/@fontsource/golos-text/files/golos-text-cyrillic-{weight}-normal.woff2')
  latin=TTFont(root/f'frontend/node_modules/@fontsource/golos-text/files/golos-text-latin-{weight}-normal.woff2')
  from fontTools.merge import Merger
  import tempfile
  with tempfile.TemporaryDirectory() as temp:
   paths=[]
   for index,face in enumerate([latin,font]):
    face.flavor=None;p=Path(temp)/f'{index}.ttf';face.save(p);paths.append(str(p))
   merged=Merger().merge(paths);merged.save(out/f'fonts/golos-{name}.ttf')
 shutil.copy2(root/'frontend/node_modules/@fontsource/golos-text/LICENSE',out/'fonts/OFL.txt')
icons=dict(re.findall(r"(\w+):\s*'([^']+)'",(root/'launcher/src/components/Icon.vue').read_text()))
icons.update(network='M5 19v-4h3v4H5Z M11 19V9h3v10h-3Z M17 19V3h3v16h-3Z',potion='M9 3h6 M10 3v6L5 18a2 2 0 0 0 2 3h10a2 2 0 0 0 2-3l-5-9V3 M8 14h8',list='M8 5h13 M8 12h13 M8 19h13 M3 5h.01 M3 12h.01 M3 19h.01',target='M12 2v4 M12 18v4 M2 12h4 M18 12h4 M19 12a7 7 0 1 1-14 0 7 7 0 0 1 14 0Z',run='M13 4a2 2 0 1 1 4 0 2 2 0 0 1-4 0Z M12 8l-3 6 5 2-3 6 M12 8l5 4 4-1 M12 8 7 9 5 12 M9 14 5 20 2 21',sun='M12 2v2 M12 20v2 M2 12h2 M20 12h2 M5 5l1 1 M18 18l1 1 M5 19l1-1 M18 6l1-1 M17 12a5 5 0 1 1-10 0 5 5 0 0 1 10 0Z',eye='M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z',cube='m12 2 9 5v10l-9 5-9-5V7l9-5Z M3 7l9 5 9-5 M12 12v10',bar='M3 9h18v6H3z M6 12h9')
modules = json.loads((root/'launcher/resources/client/modules.json').read_text())
required = {module['icon'] for module in modules}
icons['chart'] = 'M3 4v16h18 M6 16l5-6 4 3 6-7'
assert required <= icons.keys(), required - icons.keys()
atlas=Image.new('RGBA',(512,1024));manifest={}
for index,(name,path) in enumerate(icons.items()):
 svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="{path}"/></svg>'
 icon=Image.open(BytesIO(cairosvg.svg2png(bytestring=svg.encode()))).convert('RGBA');atlas.alpha_composite(icon,((index%8)*64,(index//8)*64));manifest[name]=index
atlas.save(out/'textures/gui/icons.png');(out/'icons.json').write_text(json.dumps(manifest))
print('Prepared background, logo, icon atlas and Golos Text fonts')
