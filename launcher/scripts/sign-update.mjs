import {readFile,writeFile,stat}from'node:fs/promises';import{createReadStream}from'node:fs';import{createHash,sign,createPublicKey}from'node:crypto';import path from'node:path';import os from'node:os';
const file=process.argv[2];if(!file)throw new Error('Provide release zip path');
const version=JSON.parse(await readFile(new URL('../package.json',import.meta.url),'utf8')).version;
const name=path.basename(file);if(name!==`APEX-Client-${version}-x64.zip`)throw new Error('Archive name/version mismatch');
const privateKey=await readFile(path.join(os.homedir(),'.config','apex-launcher-signing','private.pem'));
const pinned=await readFile(new URL('../resources/client/update-key.pem',import.meta.url),'utf8');if(createPublicKey(privateKey).export({format:'pem',type:'spki'})!==pinned)throw new Error('Signing key does not match pinned key');
const hash=createHash('sha256');for await(const chunk of createReadStream(file))hash.update(chunk);
const manifest={version,url:`https://mc-apex.ru/launcher/releases/${name}`,sha256:hash.digest('hex'),size:(await stat(file)).size};const payload=Buffer.from(JSON.stringify(manifest));
await writeFile(path.join(path.dirname(file),'update.json'),JSON.stringify({payload:payload.toString('base64'),signature:sign(null,payload,privateKey).toString('base64')})+'\n');console.log('Signed release',version,manifest.size);
