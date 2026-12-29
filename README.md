# DonutRTP

A DonutSMP-style random teleport plugin for Paper. Run `/rtp` to open the classic three-dimension selector.

## Menu
- Overworld (grass block)
- Nether (netherrack)
- End (end stone)

Players can also use `/rtp overworld`, `/rtp nether`, or `/rtp end`. `/wild` is an alias for `/rtp`.

## Teleport behavior
- Searches for a safe random location inside each dimension's configured radius.
- Skips liquid, dangerous ground, ocean and river biome locations.
- Uses asynchronous Paper chunk loading so chunk generation does not block the server thread.
- Starts a five-second action-bar warmup after a safe location is found.
- Movement or damage cancels the warmup; looking around does not.
- Default cooldown is disabled.

## Configuration
Edit `plugins/DonutRTP/config.yml`:
- Set each dimension's `world` to your actual Bukkit world name.
- Configure `center-x`, `center-z`, and `radius` separately for each dimension.
- Set `enabled: false` to hide availability for a dimension (the menu entry remains visible but reports unavailable).
- Set `settings.cooldown-seconds` to configure a cooldown.

Use `/rtp reload` after editing the config.

Default world names are `world`, `world_nether`, and `world_the_end`. Change these if your server uses different names.

## Build
Run `mvn clean package`. Output: `target/DonutRTP.jar`.

GitHub Actions increments the plugin version and publishes a GitHub Release with the built JAR on each push to `main`.
