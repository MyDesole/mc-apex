const {t:__t}=require('./i18n.cjs');
const fs = require('node:fs/promises');
const path = require('node:path');
const { createHash } = require('node:crypto');
const { execFile } = require('node:child_process');
const { promisify } = require('node:util');
const exec = promisify(execFile);
const {syncResourcepacks}=require('./resourcepacks.cjs');
const {installOptimizations,applyPerformance}=require('./optimizations.cjs');
const {fetchDependency,mirrorRuntime}=require('./downloads.cjs');
const BOOTSTRAP=require('../resources/client/bootstrap.json');
const MC = '1.8.9';
const FORGE = '1.8.9-11.15.1.2318-1.8.9';
function offlineUuid(name) {
  const b = createHash('md5').update('OfflinePlayer:' + name).digest();
  b[6] = (b[6] & 15) | 48; b[8] = (b[8] & 63) | 128;
  return b.toString('hex');
}
async function verifyJava(file) {
  const probe = /javaw\.exe$/i.test(file) ? path.join(path.dirname(file), 'java.exe') : file;
  const { stderr, stdout } = await exec(probe, ['-version'], { timeout: 10000, windowsHide: true });
  if (!/version "1\.8\./.test(stderr + stdout)) throw new Error(__t("Для Minecraft 1.8.9 нужна Java 8. Выберите Java 8 или оставьте путь пустым для автоматической установки."));
  return file;
}
async function fetchJson(url) {
  const response = await fetchDependency(url);
  if (!response.ok) throw new Error(__t("Сервер загрузки недоступен ({0})",[response.status]));
  return response.json();
}
async function installGame({ root, settings, modRoot, update, runtimeOptions={} }) {
  const core = require('@xmcl/core');
  const install = require('@xmcl/installer');
  const folder = core.MinecraftFolder.from(root);
  await fs.mkdir(root, { recursive: true });
  const runtime = mirrorRuntime(install.createDefaultNodeInstallRuntime({ maxConcurrency: 6,...runtimeOptions }));
  const files = async (label, items) => {
    update({ phase: 'installing', message: label });
    await install.executeInstallManifest({ schemaVersion: 1, tasks: [{ id: label, type: 'files', files: items.filter(Boolean) }] }, runtime);
  };
  let javaPath = settings.javaPath;
  if (javaPath) await verifyJava(javaPath);
  else {
    const destination = path.join(root, 'runtime', 'java8');
    javaPath = path.join(destination, process.platform === 'win32' ? 'bin/java.exe' : 'bin/java');
    try { await verifyJava(javaPath); }
    catch {
      update({ phase: 'installing', message: __t("Установка Java 8") });
      const os = { win32: 'windows', linux: 'linux', darwin: 'mac' }[process.platform];
      if (!os || process.arch !== 'x64') throw new Error(__t("Пока поддерживается Windows/Linux x64. Выберите Java 8 вручную."));
      const pinned=BOOTSTRAP.java[process.platform];
      const assets=pinned?null:await fetchJson(`https://api.adoptium.net/v3/assets/latest/8/hotspot?architecture=x64&image_type=jre&os=${os}&vendor=eclipse`);
      const pkg=pinned?{link:pinned.url,checksum:pinned.sha256,size:pinned.size}:assets[0]?.binary?.package;
      if (!pkg?.checksum || !pkg?.link?.startsWith('https://')) throw new Error(__t("Не найдена Java 8"));
      await install.executeInstallWorkflow(install.createZuluRuntimeInstallWorkflow({ runtime: { url: pkg.link, sha256: pkg.checksum, size: pkg.size, os: process.platform, architecture: 'x64', features: [] }, destination, executable: javaPath }), runtime);
      await verifyJava(javaPath);
    }
  }
  update({ phase: 'installing', message: __t("Проверка Minecraft 1.8.9") });
  const info=BOOTSTRAP.minecraft;
  if(info.id!==MC)throw new Error(__t("Повреждены данные установки Minecraft"));
  await files(__t("Данные Minecraft"),[{...install.resolveMinecraftVersionJsonInstallFile(info,folder),replace:false,checksum:{algorithm:'sha1',value:info.sha1}}]);
  let version = await core.Version.parse(root, MC);
  await files(__t("Клиент Minecraft"), [install.resolveMinecraftJarInstallFile(version)]);
  const url=BOOTSTRAP.forge.url,sha1=BOOTSTRAP.forge.sha1;
  update({ phase: 'installing', message: __t("Установка Forge") });
  const forge = await install.executeInstallWorkflow(install.createModernForgeInstallWorkflow({ id: 'forge', minecraft: folder, minecraftVersion: MC, artifactVersion: FORGE, java: javaPath,
    installer: { path: path.join(root, 'cache', 'forge-installer.jar'), urls: [url], checksum: { algorithm: 'sha1', value: sha1 }, validator: 'zip' }, installOptions: { versionId: 'apex-1.8.9' } }), runtime);
  const versionId = forge.version;
  version = await core.Version.parse(root, versionId);
  await files(__t("Библиотеки Minecraft и Forge"), install.resolveLibraryInstallFiles(version.libraries, folder));
  await install.executeInstallManifest(install.resolveAssetMetadataInstallManifest(version, folder), runtime);
  await files(__t("Звуки и ресурсы Minecraft"), await install.resolveAssetObjectInstallFiles(version, folder));
  const source = path.join(modRoot, 'apex-mod.jar');
  const expected = (await fs.readFile(path.join(modRoot, 'apex-mod.sha256'), 'utf8')).trim();
  const jar = await fs.readFile(source);
  if (createHash('sha256').update(jar).digest('hex') !== expected) throw new Error(__t("Повреждён APEX-мод. Переустановите клиент."));
  await fs.mkdir(path.join(root, 'mods'), { recursive: true });
  await fs.writeFile(path.join(root, 'mods', 'apex-mod.jar.tmp'), jar);
  await fs.rename(path.join(root, 'mods', 'apex-mod.jar.tmp'), path.join(root, 'mods', 'apex-mod.jar'));
  await require('./game-settings.cjs').retireLegacyFreelook(root);
  await installOptimizations(root,update);await applyPerformance(root,settings.performance);
  const optifine=await require('./optifine.cjs').installOptifine(root,settings.optifine!==false,update);if(optifine.installed)await require('./optifine.cjs').applyOptifinePreset(root,settings.performance);if(optifine.warning)update({optimizationWarning:optifine.warning});
  update({phase:'installing',message:__t("Подключение ресурспаков из .minecraft")});await syncResourcepacks(root);
  await require('./splash.cjs').prepareSplash(root);
  return { version, javaPath };
}
async function launchGame({ root, settings, user, bridge, installed, minecraftProfile, launch = require('@xmcl/core').launch }) {
  const name = user?.minecraft_username;
  if (!/^[a-zA-Z0-9_]{3,16}$/.test(name || '')) throw new Error(__t("Сначала привяжите Minecraft-ник в профиле сайта"));
  let javaPath = installed.javaPath;
  if (process.platform === 'win32' && /java\.exe$/i.test(javaPath)) {
    const windowed = path.join(path.dirname(javaPath), 'javaw.exe');
    try { await fs.access(windowed); javaPath = windowed; } catch { /* Custom Java distributions can omit javaw. */ }
  }
  if(minecraftProfile&&(!/^[a-f0-9]{32}$/i.test(minecraftProfile.id||'')||minecraftProfile.name!==name||typeof minecraftProfile.accessToken!=='string'||minecraftProfile.accessToken.length<20))throw new Error(__t("Некорректная сессия лицензии Minecraft"));
  return launch({ gamePath: root, version: installed.version, javaPath,
    gameProfile: { name, id: minecraftProfile?.id||offlineUuid(name) }, accessToken: minecraftProfile?.accessToken||'0', userType: minecraftProfile?'mojang':'legacy',
    launcherName: 'APEX', launcherBrand: 'APEX', minMemory: Math.min(settings.memory,1024), maxMemory: settings.memory,
    resolution: { width: 1280, height: 720, fullscreen: settings.fullscreen },
    extraJVMArgs: ['-Dlog4j2.formatMsgNoLookups=true','-XX:+UseG1GC','-XX:+ParallelRefProcEnabled','-XX:MaxGCPauseMillis=50','-XX:+DisableExplicitGC','-XX:G1ReservePercent=20'],
    extraExecOption: { windowsHide: false, env: { ...process.env, APEX_BRIDGE_PORT: String(bridge.port), APEX_BRIDGE_TOKEN: bridge.token } },
  });
}
module.exports = { offlineUuid, verifyJava, installGame, launchGame };
