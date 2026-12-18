# Villager Trade Finder

Everything for villager trading. Remembers every villager you meet and what it sells,
rerolls any villager until it offers the trade you want, and levels villagers up by
trading with them, fetching materials from chests you mark.

## Features

### Villager memory and labels
- **Remembers every villager** with a job: where it is, its level, and its trades
  (learned the first time anyone opens its trade screen). Saved per world and server.
- **Labels over villagers** you can see: job, level and, close up, all their trades.
- **Villagers tab**: type a trade or job ("tripwire hook", "mending", "fletcher") and
  matching villagers light up green in the world and in the list, nearest first, with
  distance and coordinates. No more opening every villager in a big trading hall.

### Rerolling (any job)
- Works with **every job and workstation**: lecterns, fletching tables, composters,
  cauldrons, and modded ones too (it asks the game which block is whose job site).
- **Librarians**: pick enchanted books by name or by item ("pick" shows everything for a
  pickaxe), filter by Selected, ★ Recommended, Weapons, Tools, Armor, Bows or Server, set a
  minimum level and maximum price. Datapack and plugin enchantments are supported.
- **Any other trade**: `/tf want <item>` or **Reroll** on the Villagers tab rerolls until a
  trade mentions what you typed (only a villager's first-level trades can be rerolled).
- **No lost workstations**: fetches ones that roll away, by walking or Baritone.
- **Best tool automatically**: uses the fastest fitting tool from your whole inventory and
  switches to another before one breaks.
- **Lock it in**: trades once as soon as it's found, so the villager keeps the trade.

### Leveling villagers up (automation)
- **Goals in order**: `/tf level fletcher until tripwire hook`, then
  `/tf level leatherworker until saddle` (saddles last), then `/tf level start`. Or pick a
  villager on the Villagers tab, type what you want and press **Level up**.
- Trades with each villager of that job, nearest first, choosing the trades that give the
  most villager XP that you can pay for, and lets it level up between trades.
- **When it gets the trade**, it notes it ("Has: 8 Tripwire Hook → 1 Emerald") and moves on.
  **When it can't** any more (e.g. a master fletcher without tripwire hooks), it marks the
  villager ("No tripwire hook") and moves on to the next.
- **Storage chests**: look at a chest and press `K` to mark it. `/tf storage only stick, flint`
  limits a chest to some items; others take anything. The bot walks there to fetch materials
  and to put away what it bought, remembering what each chest held.
- **Out of stock**: moves on to other villagers and comes back after a restock.
- **Looks after you**: eats when hungry, sleeps in a nearby bed at night, and pauses, walks
  away, warns or stops when a hostile mob comes close or you get hurt (your choice).

### Everywhere
- **Looks human**: smooth head turning and smooth walking turns, with a wait between steps.
- **Status panel** while working, a sound and pop-up when a trade is found, and a History tab.
- **Safety stops** for damage, hunger, a reroll limit, running out of workstations, and
  villagers that were already traded with. Can pause while another player is nearby.
- **Profiles** of enchantment picks, auto-loaded per server, shareable as text.
- Works with **Mod Menu**.

## Usage

Keys (change them in Controls): `I` choose the villager whose workstation you look at,
`C` open the screen, `U` start/stop, `J` pause, `K` mark a storage chest.

**Reroll**: put the villager in a small space next to its workstation, carry spare
workstations and a tool. Look at the workstation, press `I`, then press `C` and pick
enchantments (librarians), or use `/tf want <item>`.

**Level up**: mark your storage chests with `K`, add goals with `/tf level <job> [until <item>]`
and run `/tf level start`.

Commands (`/tradefinder` or `/tf`): `select [manual]`, `search [<enchantment> [level] [maxPrice]]`,
`want <item>`, `want-under <price> <item>`, `level <job> [until <item>]`,
`level start|stop|list|clear`, `storage only <items>|any|list|clear`, `pause`, `stop`, `config`.

## Requirements

- Minecraft 26.4.1
- Fabric Loader 0.20.1 or newer
- Fabric API
- Client side only: works on any server.
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) (opens the screen from
  the mods list) and Baritone (for walking).

## Building

Requires the tools in `..\.tools` (Java 25 and a Gradle home):

```
.\build.ps1                    # build; the jar goes to build\libs
.\build.ps1 test               # unit tests
.\build.ps1 runClientGameTest  # plays the mod in a real game and saves screenshots
```

## License

MIT, see `LICENSE`.

The icon is a placeholder drawn by `art/make_icon.py`; a hand-drawn icon replaces it before release.
