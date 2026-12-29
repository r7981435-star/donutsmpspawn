# DonutSMPSPawn

A lightweight Paper plugin that provides a multi-location spawn selector with a cancellable five-second teleport warmup.

## Requirements
- Paper or a compatible Bukkit server
- Java 21+

## Commands
| Command | Description | Permission |
|---|---|---|
| /spawn | Opens the spawn selector menu | donutspawn.use |
| /setspawn <name> | Saves or replaces a spawn at your current location | donutspawn.admin |
| /delspawn <name> | Deletes a saved spawn | donutspawn.admin |

Spawn names are case-insensitive and may contain letters, numbers, underscores, and hyphens (up to 32 characters).

## Teleport behavior
- Selecting a spawn starts a five-second countdown.
- The action bar displays the remaining time.
- Any positional movement cancels the teleport (looking around does not).
- Taking damage cancels the teleport.
- Disconnecting cancels the pending teleport.
- The destination preserves world, coordinates, yaw, and pitch.

## Setup
1. Put the JAR in the plugins folder.
2. Restart the server.
3. Stand at each desired location and run /setspawn <name>.
4. Players can run /spawn and choose a location.

Locations are saved in plugins/DonutSMPSPawn/spawns.yml.

## Build
Run mvn clean package. The output is target/DonutSMPSPawn.jar.

GitHub Actions builds the JAR on every push and uploads it as a workflow artifact.
