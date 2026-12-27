# NotDonutMarket

<div align="center">

![NotDonutMarket — Dynamic Pixel Marketplace](NotDonutMarket_%20Dynamic%20Pixel%20Marketplace.png)

# NotDonutMarket

### Dynamic worths. Everywhere.

A dynamic market display plugin for **Ultimate Donut SMP V2 (UDS2)**.

[**Latest Release**](https://github.com/r7981435-star/udsworthfluctuation/releases/latest) · [**Source Code**](https://github.com/r7981435-star/udsworthfluctuation) · [**Report an Issue**](https://github.com/r7981435-star/udsworthfluctuation/issues)

</div>

---

## At a glance

| | |
|---|---|
| **Project** | NotDonutMarket |
| **Current release line** | 1.6.0 |
| **Target server** | Paper 26.4.1 |
| **Java** | 25 |
| **Core integration** | UltimateDonutSmp2 |
| **Packet integration** | ProtocolLib 5.5.0-SNAPSHOT or a compatible build |

> [!IMPORTANT]
> **Compatibility is verified only on Paper 26.4.1 with Java 25.** Functionality on every other Minecraft, Paper, or server-software version is **unverified** and is not guaranteed.

> [!NOTE]
> **Development disclosure:** Everything in this project—including its code, configuration, and documentation—is made using ChatGPT.

## What it does

NotDonutMarket adds a moving market to UDS2's existing worth system. Individual item prices fluctuate independently, while occasional economy-wide events move prices across the market together.

It displays current worth in supported inventory views without permanently rewriting items just to show their price. The `/shop` and `/ah` (Auction House) interfaces are intentionally excluded.

## Visual reference

The following images are the original project reference images.

### Worth display across inventories

Shows the general worth-display concept. **Current behavior intentionally excludes `/shop` and `/ah`**, even though those older illustrative screenshots show them.

![NotDonutMarket inventory showcase](NotDonutMarket%20Plugin%20Showcase-1.png)

### How the market works

Shows the UDS2 base worth, independent item fluctuations, global economy events, and the display-only lore process.

![NotDonutMarket price mechanics](NotDonutMarket%20Price%20Mechanics%20Infographic-2.png)

## Features

- **UDS2 worth integration** — uses UDS2's existing worth manager and keeps its `/worth` and `/sell` systems.
- **Shared market** — all players see the same server-wide prices.
- **Independent item movement** — item multipliers update every 15–120 seconds, usually within 30–60 seconds.
- **Noticeable price swings** — stronger 4.5–6.5% movements, with occasional 8–16% item drops.
- **Minimum movement for low-value items** — items with small worth values can still receive a meaningful change instead of repeatedly moving by only a cent.
- **Global economy events** — occasional market-wide rises and drops affect the whole economy.
- **Persistent market state** — base prices, item multipliers, and the global economy multiplier are saved across restarts.
- **Generated starting values** — vanilla items without an existing UDS2 worth entry can receive generated starting values.
- **No overwrite of UDS2 worth.yml** — live worth values are adjusted in memory; the original UDS2 worth configuration is not overwritten.
- **Display-only worth lore** — outgoing item display copies receive the worth line; the actual server-side item is not permanently modified for display.
- **Shop and auction exclusions** — `/shop` and `/ah` do not receive worth lore; supported inventories such as player inventory, chests, ender chests, and `/sell` continue to display it.
- **Live open-inventory updates** — priced slots in open inventories are resent periodically so displayed worth can keep up with market changes.
- **UDS2 worth line styling** — preserves the default worth line colors and amount format, with a dark-gray `~` before the green dollar sign: `&8~&#00FC00$ &f%price%`.
- **Worth display enforcement** — forces UDS2's per-player Worth Display setting on, including for players who toggle it off.

## Requirements

- **Paper 26.4.1**
- **Java 25**
- **UltimateDonutSmp2**
- **ProtocolLib 5.5.0-SNAPSHOT** or a compatible build for the target server version

[UltimateDonutSmp2](https://github.com/BeestoXd/UltimateDonutSmp-V2/tree/main) · [ProtocolLib](https://github.com/dmulloy2/ProtocolLib)

PlaceholderAPI is **not required**.

## Commands and permissions

| Command | Description |
|---|---|
| `/market` | View the global economy level and the biggest item price movements. |
| `/market reload` | Reload this plugin's configuration and reapply prices. |

| Permission | Description |
|---|---|
| `notdonutmarket.admin` | Allows administrative market actions, including reload. Granted to operators by default. |

## Configuration

Configuration file: `plugins/NotDonutMarket/config.yml`

- `item-random-down`, `item-random-up`, and `item-crash-*` control individual item volatility.
- `minimum-price-change` sets the minimum dollar movement for an item update.
- `economy-event-*` settings control economy-wide rises and drops.
- The global multiplier compounds over time and is clamped by `economy-minimum-multiplier` and `economy-maximum-multiplier`.

New settings are merged into an existing configuration on startup without overwriting existing custom values.

## Installation

1. Make sure the server is running **Paper 26.4.1 on Java 25**.
2. Install the required UDS2 and ProtocolLib dependencies.
3. Place the NotDonutMarket JAR in the server's `plugins` directory.
4. Start or restart the server.
5. Review `plugins/NotDonutMarket/config.yml` and adjust the market settings if desired.

## Releases and versioning

Download compiled JARs from the [GitHub Releases page](https://github.com/r7981435-star/udsworthfluctuation/releases).

Every release must keep the version synchronized in both `pom.xml` and `src/main/resources/plugin.yml`.

The project uses semantic versioning:

- **Patch** — fixes and small corrections.
- **Minor** — backward-compatible features.
- **Major** — breaking changes.

Pushing a versioned commit to `main` triggers the GitHub Actions build. On success, the workflow publishes a GitHub Release with the compiled JAR attached. The Actions build artifact is also retained for 90 days.

---

<div align="center">

**NotDonutMarket — because every item has value.**

Made using ChatGPT.

</div>
