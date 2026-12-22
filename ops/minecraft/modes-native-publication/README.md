# Native mode publication

ModePublisher in minecraft-donor-plugin reads all public FastBridge map keys
and five distinct native statistics stores. GemRush wins/kills come from the
existing ApexRift lobby display statistics; no gameplay counters are invented.

For a live update compile only ModePublisher.java against the current
ApexSocial.jar, server core, Alley and BedWars JARs. Compare javap -private
output for the original and replacement class; the member schema must match.
Overlay only ru/mcapex/social/ModePublisher.class in a copy of the current JAR.
Verify every other entry is byte-identical. Keep a backup of the original JAR.

ModesPublisherPatch uses normal JVM instrumentation to replace that one class
and requests one publication on the main thread. The existing periodic sender
then uses the updated method bodies. It checks the required native fields before
redefinition. The staged directory needs to be writable by the Minecraft user
for APPLIED/FAILED status. AttachPublisher runs as that user. With systemd
PrivateTmp use nsenter --target PID --mount; do not turn off service isolation.

Compile the agent against the server core, with Agent-Class: ModesPublisherPatch
and Can-Redefine-Classes: true. Pass the staged directory containing
ModePublisher.class as the agent argument. Never package the replacement class
inside the agent JAR. Verify APPLIED, the live API data and the next periodic
snapshot before replacing the installed JAR with the verified candidate.

Deployment 2026-12-22: only ModePublisher.class changed, the JVM PID remained
unchanged. Native fixture verification found 36 ranked 16x1 records and 57
parkour records; website verification exposed all five archives/current tables
and the existing GemRush wins/kills. Raw player files and compiled JARs are not
included in this directory.
