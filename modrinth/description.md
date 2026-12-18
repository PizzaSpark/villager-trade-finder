# Villager Trade Finder

Stop rerolling librarians by hand. Pick the enchanted books you want, look at a librarian's
lectern and press start. The mod breaks and replaces the lectern, checks the librarian's new
trades each time, and stops the moment one matches.

## What it does on its own

This mod plays for you while a search runs. Be clear about that before using it on a server:

- **Talks to the librarian** to read its trades (the trade screen closes straight away).
- **Breaks the lectern** with the axe in your hand and **places it back** from your inventory.
- **Walks** a few blocks to pick up a lectern that rolled out of reach, then walks back.
  This is normal walking (sneaking, so it can't fall off an edge): no teleporting, no speed or flying.
  With Baritone installed you can let Baritone do the walking instead.
- **Buys the trade once** when found, if you turn on "Lock in the trade", so the librarian keeps it.

**Some servers don't allow automation like this. Check the server's rules first.**

## Features

- **Pick what you want**: search by name or by item ("pick" shows everything for a pickaxe),
  filter by Selected, ★ Recommended, Weapons, Tools, Armor, Bows or Server. Each enchantment
  shows the items it goes on and its emerald price range. Set a minimum level and a maximum price.
- **Server enchantments**: datapack enchantments are listed by themselves. Plugin enchantments
  that only exist as text on the book (like "Lifesteal III") are learned the first time a
  librarian offers one, or you can add them by name.
- **No lost lecterns**: counts your lecterns, fetches ones that roll away, and tells you if one
  lands somewhere you can't reach.
- **Safety stops**: before your axe breaks, when you take damage, when you get hungry, after a
  set number of rerolls, when you run out of lecterns, or if the librarian was already traded
  with. Can pause while another player is nearby.
- **Looks human**: smooth head turning with an adjustable speed, and a wait between steps.
- **Status panel** while searching: rerolls, time, rerolls per minute, lecterns left and the
  latest books. A sound and a pop-up when the trade is found, and a History tab with every reroll.
- **Profiles**: save sets of enchantments, load one automatically on a given server, and share
  them as text with Copy and Paste.
- Changes are drafts until you press **Save**. Works with **Mod Menu**.

## How to use

1. Put the librarian in a small space next to its lectern. Keep the side of the lectern you
   stand on open, so dropped lecterns can be picked up. Hold an axe and carry spare lecterns.
2. Look at the lectern and press `I` (or `/tradefinder select`).
3. Press `C`, tick the enchantments you want and press **Start search**. `O` starts and stops,
   `J` pauses.

Commands: `/tradefinder` (or `/tf`) `select`, `search`, `search <enchantment> [level] [maxPrice]`,
`pause`, `stop`, `config`.

## Requirements

- Minecraft 26.4.1, Fabric Loader 0.20.1+, Fabric API.
- Client side only: install it on your game, not the server.
- Optional: Mod Menu, Baritone.

Source code and issues: [GitHub](https://github.com/PizzaSpark/villager-trade-finder). MIT license.
