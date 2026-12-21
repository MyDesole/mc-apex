# Сетевая проверка погони

Только изолированный локальный сервер, без боевых миров и плагинов.
Порты 25666–25668 должны быть свободны. Нужны Java 17, Node.js и Mineflayer.

Создать пустой каталог стенда; скопировать проверяемое ядро как server.jar.
Скомпилировать CombatNetworkProbe.java против этого ядра и собрать плагин
с plugin.yml:

```yaml
name: CombatNetworkProbe
version: test
main: CombatNetworkProbe
commands:
  netprobe: {}
```

Плагин положить в plugins/. Записать eula=true в eula.txt.
server.properties:

```properties
server-ip=127.0.0.1
server-port=25666
online-mode=false
level-type=FLAT
generate-structures=false
spawn-monsters=false
spawn-animals=false
view-distance=2
spawn-protection=0
allow-flight=true
```

Запуск:

```sh
PROBE_SERVER=/absolute/path/to/stand \
PROBE_JAVA=/absolute/path/to/java \
MINEFLAYER_PATH=/absolute/path/to/node_modules/mineflayer \
node run.cjs
```

Стенд запускает ядро и два настоящих протокольных клиента через TCP-прокси,
задерживающие каждое направление на половину заданного RTT. Проверяются
все девять пар 20/60/150 мс, открытая погоня и погоня вдоль стены.
Цель движется 3 блока/с, атакующий следует на 2,45 блока с ударами раз
в 650 мс. Плагин фиксирует принятые события урона; каждый сценарий требует
не менее двух. Предупреждения движения и пропуска тиков проваливают прогон.
Античит и боевые плагины в этом тесте не участвуют.

Проверку отказа сквозь стену, сохранения лимита дистанции и воспроизведение
исходной ошибки выполняет соседний tests/run.sh с ReachProbe.java.
