# Villager Trade Finder

Everything for villager trading, in one client-side mod. It **remembers every villager** and
what it sells, **rerolls any villager** until it offers the trade you want, and **levels
villagers up** by trading with them, fetching materials from chests you mark.

## What it does on its own

Rerolling and leveling play for you while they run. Be clear about that before using them on
a server:

- **Talks to villagers** to read their trades and **trades with them** (when leveling up, or
  once to lock in a found trade).
- **Breaks a villager's workstation** with the best tool you carry and **places it back** from
  your inventory.
- **Walks** to dropped workstations, to villagers, to your marked storage chests (opening them
  to take materials and put away what it bought) and to a nearby bed at night. This is normal
  walking: no teleporting, no speed or flying. With Baritone installed you can let Baritone walk.
- **Eats** your food when hungry, **sleeps** in a bed at night, and reacts to hostile mobs
  (pause, walk away, warn or stop: your choice).

Nothing runs until you start it. **Some servers don't allow automation like this. Check the
server's rules first.** Labels, memory and the Villagers tab are not automation and are always safe.

## Features

**Villager memory.** Every villager with a job is remembered per world and server: where it
is, its level and its trades. Labels over villagers show their job, level and trades. The
**Villagers tab** finds a trade in a big trading hall: type "tripwire hook" and the right
villagers light up green.

**Reroll any job.** Lecterns, fletching tables, composters, cauldrons and modded workstations
all work. Librarians get the full enchantment picker (search, filters, minimum level, maximum
price, datapack and plugin enchantments); any other trade by name with `/tf want <item>`.
Uses the best tool from your inventory and never breaks one.

**Level up villagers.** Set goals in order, e.g. fletchers until tripwire hooks, then
leatherworkers until saddles. It trades for the most XP, waits for level-ups, marks villagers
that can no longer offer what you want and moves on, comes back after restocks, and keeps
storage tidy. Chests can be limited to certain items.

Also: smooth head turning and walking, a status panel, sound and pop-up when found, a history
of rerolls, profiles, safety stops, and Mod Menu support.

## How to use

`I` choose the villager whose workstation you look at · `C` open the screen · `U` start/stop ·
`J` pause · `K` mark a storage chest.

- **Reroll**: look at the workstation, press `I`, then pick enchantments with `C` (librarians)
  or use `/tf want <item>`.
- **Level up**: mark chests with `K`, `/tf level fletcher until tripwire hook`, `/tf level start`.

## Requirements

- Minecraft 26.4.1, Fabric Loader 0.20.1+, Fabric API.
- Client side only: install it on your game, not the server.
- Optional: Mod Menu, Baritone.

Source code and issues: [GitHub](https://github.com/PizzaSpark/villager-trade-finder). MIT license.
