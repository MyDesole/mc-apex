import {generateKeyPairSync,createPublicKey}from'node:crypto';import{readFile,writeFile,mkdir}from'node:fs/promises';import os from'node:os';import path from'node:path';
const dir=path.join(os.homedir(),'.config','apex-launcher-signing');await mkdir(dir,{recursive:true,mode:0o700});
const privateFile=path.join(dir,'private.pem');let privateKey;try{privateKey=await readFile(privateFile,'utf8')}catch{const keys=generateKeyPairSync('ed25519');privateKey=keys.privateKey.export({type:'pkcs8',format:'pem'});await writeFile(privateFile,privateKey,{mode:0o600});}
const publicKey=createPublicKey(privateKey).export({type:'spki',format:'pem'});await writeFile('resources/client/update-key.pem',publicKey);console.log('Public update key prepared. Private key stays outside the repository.');
