# Lifesteal

Paper plugin for a Lifesteal SMP.

## Mechanics
- Players start with 10 hearts by default.
- Every death costs the player one heart. If another player caused the death, the killer gains one heart.
- At zero hearts, the player is eliminated and permanently banned until another player revives them.
- Heart count controls the player's maximum health (two health points per heart).
- Use a crafted Heart item to gain one heart, up to the configured maximum.
- `/withdraw [amount]` turns hearts into physical Heart items. Players must keep at least one heart.
- `/hearts` displays your current count.

## Crafting
- **Heart:** Nether Star in the center, surrounded by eight Gold Ingots.
- **Revive Beacon:** Beacon in the center, surrounded by eight Diamonds.
- Recipes create uniquely tagged items; renamed vanilla items cannot imitate them.

## Revive beacons
Place a crafted Revive Beacon and right-click it. Choose an eliminated player from the GUI. The beacon is consumed, the player is unbanned, and they return with the configured revived heart count. On their next join they receive Totem of Undying particles and the totem-pop sound.

Only players eliminated by this plugin appear in the revive menu. Other server bans are not affected.

## Commands
- `/withdraw [amount]`
- `/hearts`
- `/lifesteal reload` (admin)
- `/lifesteal sethearts <online-player> <amount>` (admin)

## Configuration
Edit `plugins/Lifesteal/config.yml`:
- `starting-hearts`: starting hearts for new players (default 10)
- `max-hearts`: maximum hearts (default 20)
- `min-hearts`: minimum stored hearts (default 0; withdrawals still keep at least 1)
- `revived-hearts`: hearts given after revival (default 10)

## Build
Run `mvn clean package`. Output: `target/Lifesteal.jar`.
GitHub Actions builds with Java 21 and publishes a versioned release on pushes to main.
