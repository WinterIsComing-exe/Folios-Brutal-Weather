# Release and dedicated-server checklist

## Server setup

1. Install Minecraft 1.21.1 and NeoForge 21.1.72 or newer in the 21.1 line.
2. Install the same Folio's Brutal Weather release JAR on the dedicated server and each connecting client.
3. Start the server once, then review `serverconfig/foliosbrutalweather-server.toml`.
4. Confirm the world has a recent backup before enabling terrain damage or ember fires.
5. Verify the server's `doFireTick` gamerule matches the intended fire behavior.

## Gameplay smoke checks

- Run `/fbw`, `/fbw profile`, and `/fbwclient hud`; verify live phase, intensity, anomaly, wind, shelter, and core telemetry.
- Run `/fbwclient bolts 60 all` and `/fbwclient flash`; confirm visible bolt lifetimes, ribbons, and flash fadeout.
- Run `/fbw strike 6 ground true`; verify the ground warning ring and pre-echo, then place a Lightning Rod to confirm it redirects the strike.
- Run `/fbw spawn supercell_tempest 280`; verify the storm wall approaches and reaches peak overhead near `rupture`.
- Run `/fbw spawn heavy_downpour 0 rupture`; verify angled rain stops under roofs and glass, and exposed campfires extinguish.
- Run `/fbw spawn whiteout_blizzard 0 rupture`; verify warm blocks and campfire wisps during the blizzard.
- Run `/fbw spawn hailstorm 0 rupture`; verify the suspended hush, overhead shielding, and glass protection.
- Run `/fbw spawn sandstorm_haboob 0 rupture`; verify wind push, bracing reduction, and reduced visibility.
- Run `/fbw spawn acid_squall 0 rupture`; verify exposed entities are affected while submerged and roofed entities are safe.
- Run `/fbw spawn ashfall_ember 0 rupture` with `/fbw spawn heavy_downpour 0 rupture`; verify rain cancels ember ignitions.
- Run `/fbw spawn ion_storm 0 rupture` and `/fbw signature`; verify ion webs and the temporary sky freeze.
- Test `/fbw phase auto` after setting a manual phase, then switch from World A to Title to World B.
- Test deep-underground rendering and confirm a dedicated server starts without loading client-only classes.

## Release checks

- Confirm the Build and Dedicated Server Smoke workflows pass on the release commit.
- Confirm `gradle.properties` `mod_version` matches `ModConstants.MOD_VERSION` and the pushed `v*` Git tag.
- Publish a versioned tag to create a GitHub Release from the built JAR.
