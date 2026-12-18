# Villager Trade Finder

Rerolls a librarian for you until it sells the enchanted book you want. It breaks
and replaces the librarian's lectern, checks the new trades each time, and stops
when one matches.

## Features

- **Pick what you want**: search by name or by item ("pick" shows everything for
  a pickaxe). You can filter by Selected, ★ Recommended, Weapons, Tools, Armor, Bows or
  Server. Every enchantment shows the items it goes on and its emerald price range.
  Set a minimum level and a maximum price for each.
- **Server enchantments**: datapack enchantments show up by themselves. Plugin
  enchantments that only exist as text on the book (like "Lifesteal III") are
  learned the first time a librarian offers one. You can also add them by name
  from the search box.
- **No lost lecterns**: counts your lecterns, and if a broken lectern rolls out of
  reach, walks over (sneaking, so it can't fall off an edge), picks it up and
  walks back. Uses Baritone for this if Baritone is installed and you turn it on.
- **Lock it in**: can buy the trade once as soon as it's found, so the librarian
  keeps it.
- **Safety stops**: before the axe breaks, when you take damage, when you get
  hungry, after a set number of rerolls, or when you run out of lecterns. Can
  pause while another player is nearby. Stops and explains why if the librarian
  was already traded with.
- **Looks human**: smooth head turning with an adjustable speed and wait time
  between steps.
- **Status panel** while searching shows rerolls, time, rerolls per minute,
  lecterns left and the latest books. A sound and a pop-up play when the trade
  is found, and a **History** tab lists every reroll.
- **Profiles**: save sets of enchantments, load one automatically on a given
  server, and share them as text with Copy and Paste.
- Changes are drafts until you press **Save**. Closing with unsaved changes asks
  first, unless "Save automatically when closing" is on.

## Usage

1. Put the villager in a small space next to its lectern. Have an axe in your hand
   and lecterns in your inventory.
2. Look at the lectern and press `I` (or run `/tradefinder select`).
3. Press `C` to open the screen, pick the enchantments you want, and press
   **Start search**. Or press `O` to start and stop.
4. `J` pauses and resumes the search.

Commands: `/tradefinder` (or `/tf`) with `select`, `select manual`, `search`,
`search <enchantment> [level] [maxPrice]`, `pause`, `stop` and `config`.

## Requirements

- Minecraft 26.4.1
- Fabric Loader 0.20.1 or newer
- Fabric API
- Client side only: works on any server.
- Optional: [Mod Menu](https://modrinth.com/mod/modmenu) (opens the screen from
  the mods list) and Baritone (for fetching lecterns).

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
