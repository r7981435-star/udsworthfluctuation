# NotDonutMarket

A dynamic market simulation plugin that runs alongside **Ultimate Donut SMP V2**. It models the way DonutSMP's economy moves: individual item prices fluctuate, and occasionally the entire economy rises or drops together.

**Development disclosure:** Everything in this project—including its code, configuration, and documentation—is made using ChatGPT.

**Compatibility:** The verified target is **Paper 26.4.1 with Java 25**. Functionality on any version other than Paper 26.4.1 is unverified and is not guaranteed. Other server software or Minecraft/Paper versions have not been confirmed to work.

## Visual references

### Where worth lore appears

The diagrams show how item worth is displayed in player inventories, chests, ender chests, and custom inventory menus.

![Inventory and container worth display](docs/images/inventory-coverage.svg)

### How the market works

UDS2's base worth values are adjusted by independent item fluctuations and occasional global economy events; the resulting worth is shown in inventory views as display-only lore.

![NotDonutMarket price flow](docs/images/market-flow.svg)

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
- Adds the worth line to outgoing item packets, so it appears in player inventories and normal container GUIs without changing the actual server-side item.
- Re-sends only priced item slots in currently open inventories once per second. A hovered item's tooltip can therefore pick up the latest market price without closing the GUI or mutating the stored item.
- Requires ProtocolLib 5.5.0-SNAPSHOT or newer compatible build for the server's Minecraft version.

## Dependencies

- [UltimateDonutSMP2](https://github.com/BeestoXd/UltimateDonutSMP-V2/tree/main)
- [ProtocolLib](https://github.com/dmulloy2/ProtocolLib) (required for packet-only item display and live slot updates)

PlaceholderAPI is not required.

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

- Patch (1.4.1): fixes and small corrections.
- Minor (1.5.0): new features.
- Major (2.0.0): breaking changes.

Pushing a versioned commit to `main` builds the JAR and publishes a GitHub Release with the compiled JAR attached. The Actions artifact is also retained for 90 days.
