# NotDonutMarket

A dynamic market simulation plugin that runs alongside **Ultimate Donut SMP V2**. It models the way DonutSMP's economy moves: individual item prices fluctuate, and occasionally the entire economy rises or drops together.

Built for Paper 26.4.1 / Java 25. Other versions may work, but are not guaranteed.

## Features

- Hooks into UltimateDonutSmp2's existing worth manager.
- Keeps UDS2's existing `/worth` and `/sell` systems; it does not replace the economy.
- Every player sees the same server-wide prices.
- Individual item prices move independently every 15–120 seconds (usually 30–60 seconds), with stronger 4.5–6.5% swings and occasional 8–16% item drops.
- Low-priced items get a minimum $0.10 movement per update when their multiplier has room, preventing tiny one-cent changes.
- Occasional market dips affect individual items.
- **Whole-economy events** occasionally raise or drop the entire base economy, changing every item at once.
- Saves base prices, item multipliers, and the global economy multiplier across restarts.
- Adds generated starting values for vanilla items that do not already have a UDS2 worth entry.
- Changes UDS2's live worth configuration in memory; it never overwrites UDS2's original `worth.yml`.
- Replaces UDS2's default worth line with its exact default colors and amount format, adding a dark-gray `~` before the green dollar sign: `&8~&#00FC00$ &f%price%`.
- Forces UDS2's per-player Worth Display setting on, including for players who toggle it off.
- Does not refresh player inventories when market prices change. An already-rendered item's displayed worth stays as-is until that item is naturally updated or sent again; the next render uses the latest price.

## Dependencies

- [UltimateDonutSMP2](https://github.com/BeestoXd/UltimateDonutSMP-V2/tree/main)

ProtocolLib and PlaceholderAPI are planned/optional integrations; the current price engine does not require them.

## Commands

- `/market` — view the global economy level and biggest item price movements.
- `/market reload` — reload this plugin's configuration and reapply prices (admin permission).

Permission: `notdonutmarket.admin` (operator by default).

## Configuration

See `plugins/NotDonutMarket/config.yml`.

`item-random-down`, `item-random-up`, and `item-crash-*` control individual price volatility. `minimum-price-change` sets the minimum dollar movement per item update. New settings are merged into an existing config on startup without overwriting your existing custom values.

The `economy-event-*` settings control economy-wide rises and drops. The global multiplier compounds over time and is clamped between `economy-minimum-multiplier` and `economy-maximum-multiplier`.

## Releases and versioning

Each change must bump the version in both `pom.xml` and `src/main/resources/plugin.yml`. Use semantic versions:

- Patch (1.3.1): fixes and small corrections.
- Minor (1.4.0): new features.
- Major (2.0.0): breaking changes.

Pushing a versioned commit to `main` builds the JAR and publishes a GitHub Release with the compiled JAR attached. The Actions artifact is also retained for 90 days.
