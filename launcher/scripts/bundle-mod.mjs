import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { createHash } from 'node:crypto';
const source = new URL('../../minecraft-mod/forge-1.8.9/build/libs/apex-mod-forge-1.8.9-1.14.0.jar', import.meta.url);
const jar = await readFile(source).catch(() => { throw new Error('Сначала соберите minecraft-mod/forge-1.8.9 через Gradle build на JDK 17.'); });
const root = new URL('../resources/', import.meta.url);
await mkdir(root, { recursive: true });
await writeFile(new URL('apex-mod.jar', root), jar);
await writeFile(new URL('apex-mod.sha256', root), createHash('sha256').update(jar).digest('hex') + '\n');
console.log('APEX-мод включён в сборку.');
