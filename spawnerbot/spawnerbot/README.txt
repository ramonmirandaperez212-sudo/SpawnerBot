SPAWNER BOT (Fabric, Minecraft 26.2, client-side)

Keys (rebind in Controls > Spawner Bot):
  Numpad 7  stand at spawner 1, press to save
  Numpad 8  stand at spawner 2, press to save
  Numpad 9  start / stop

Behaviour: walks to a spawner spot, swings only when the attack cooldown is full
and a cave spider is in reach, then after 5 seconds with none left it walks to the
other spawner. Stops itself if it gets stuck.

BUILD THE JAR
Option A (no install): put this folder in a new GitHub repo. Actions > build > download
  the "spawnerbot-jar" artifact. Put the .jar in .minecraft/mods with Fabric API.
Option B (local): install JDK 25 and Gradle 9.5.1, run "gradle build".
  Jar ends up in build/libs/ (use the one WITHOUT -sources).
