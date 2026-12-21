# Folio's Brutal Weather

Folio's Brutal Weather is a NeoForge mod for Minecraft 1.21.1 that adds a server-authoritative, escalating weather simulation with five signature storms: Hailstorm, Sandstorm/Haboob, Acid Squall, Ashfall/Ember, and Ion Storm.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.72 or newer in the 21.1 line
- Java 21

Install the mod JAR on both the client and server. Server gameplay settings are stored per world; visual, audio, and accessibility settings are client-side.

## Features

- Storm cores move into active player clusters and advance through forecastable phases.
- Shelter, armor, shields, player grace periods, and terrain-stability rules provide hazard counterplay.
- Destructive block edits are queued and budgeted per server tick.
- Client-only atmosphere, compass/clock disruption, lightning rendering, and sound effects do not mutate inventory data or server block states.
- `/fbw` provides operator controls; `/fbwclient` exposes local diagnostics and rendering options.

## Configuration and safety

Gameplay options are in `serverconfig/foliosbrutalweather-server.toml`; client comfort and rendering options are in `foliosbrutalweather-client.toml`. Terrain damage, hail glass breakage, ember ignition, animal acid damage, armor wear, flashes, and camera effects are configurable. Terrain edits respect the configured per-tick budget and `doFireTick`.

For release validation and a dedicated-server startup checklist, see [`docs/LAUNCH_CHECKLIST.md`](docs/LAUNCH_CHECKLIST.md).

## Development

The project targets Java 21 and uses JUnit 5 for headless core-rule tests. GitHub Actions build and verify changes; use the repository's Gradle wrapper for local development.

## License

MIT. See [LICENSE](LICENSE).
