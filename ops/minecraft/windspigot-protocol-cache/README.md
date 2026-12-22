# Устранение блокировки менеджера плагинов в сетевом тракте

JFR на проде 20.12.2026 обнаружил девять ожиданий монитора
SimplePluginManager в сетевых потоках длительностью 10–18 мс.
Стек: PacketEncoder/PacketDecoder/PacketCompressor/PacketDecompressor →
PacketDataSerializer → CompatHacks.hasProtocolSupport → getPlugin.

Вместо синхронизированного поиска ProtocolSupport на каждом пакете хранится
volatile-ссылка на плагин. Наличие ссылки и isEnabled() читаются без обращения
к менеджеру. Ссылка обновляется после loadPlugin, enablePlugin, disablePlugin,
clearPlugins. Публикация после loadPlugin обеспечивает правильное значение
внутри onEnable ProtocolSupport; после enable/disable публикуется итоговое
состояние. Изменения списка плагинов в обход штатного PluginManager не поддерживаются.

Сборка принимает только проверенный SHA256 предыдущего боевого ядра:

    JAVA_HOME=/path/to/jdk17 bash build.sh input.jar candidate.jar
    JAVA_HOME=/path/to/jdk17 bash tests/run.sh candidate.jar

Тест использует заглушку ProtocolSupport без сетевых клиентов, проверяет
состояние внутри onEnable, отключение, повторное включение, очистку менеджера.
Миллион чтений в отдельном потоке должны завершиться, пока основной поток
держит монитор менеджера. На исходном ядре тест проваливается по ожиданию
монитора; на кандидате проходит.

Сетевой регрессионный прогон без заглушки: соседний
windspigot-hit-reach/tests/network/run.cjs. Он проверяет погоню и удары вдоль
стены на девяти сочетаниях RTT 20/60/150 мс. Это не тест полноценной совместимости
с настоящим ProtocolSupport: на проде используются ViaVersion, ViaBackwards,
ViaRewind, а ProtocolSupport отсутствует.

Патч меняет только CompatHacks и добавляет публикацию ссылки в четыре метода
SimplePluginManager. Не меняет PlayerConnection, проверку дистанции, историю
позиций, урон, откидывание или настройки Grim.
