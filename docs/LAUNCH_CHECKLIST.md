# Release and dedicated-server checklist

## Server setup

1. Install Minecraft 1.21.1 and NeoForge 21.1.72 or newer in the 21.1 line.
2. Install the same Folio's Brutal Weather release JAR on the dedicated server and each connecting client.
3. Start the server once, then review `serverconfig/foliosbrutalweather-server.toml`.
4. Confirm the world has a recent backup before enabling terrain damage or ember fires.
5. Verify the server's `doFireTick` gamerule matches the intended fire behavior.

## Gameplay smoke checks

- Run `/fbw status`, then `/fbw spawn hailstorm 0`; verify the storm synchronizes and shelter or an overhead shield prevents hail damage.
- Run `/fbw spawn acid_squall 0`; verify exposed players and eligible mobs are affected while submerged entities and roofed players are safe.
- Run `/fbw spawn ashfall_ember 0`; confirm ember ignition follows the terrain-damage setting and `doFireTick`.
- Run `/fbw spawn ion_storm 0`; verify hostile speed effects expire and inventory compass/clock data is unchanged.
- Test `/fbw phase auto` after setting a manual phase.
- Verify client rendering, audio, and comfort settings on a client; confirm a dedicated server starts without loading client-only classes.

## Release checks

- Confirm the Build and Dedicated Server Smoke workflows pass on the release commit.
- Check the packaged JAR version against `gradle.properties` and the in-game version output.
- Publish a versioned tag to create a GitHub Release from the built JAR.
