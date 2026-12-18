# Modrinth publishing kit: Villager Trade Finder

Everything for Modrinth's "Publishing checklist", in order. Gallery images come from the
game test in gallery mode (see "Regenerating" below), so they're real in-game screenshots.

## 1. Description (required)

- **Summary** (the one-liner under the title): `Remembers every villager's trades, rerolls any villager for the trade you want, and levels villagers up for you.`
- **Description**: paste [`description.md`](description.md).

## 2. Upload a version (required)

| Field | Value |
| --- | --- |
| File | `exports/villager-trade-finder/villager-trade-finder-0.2.0+mc26.4.1.jar` in the workspace root. Make it with `.\build.ps1 export` |
| Version number | `0.2.0` (must match `mod_version` in `gradle.properties`) |
| Version title | `Villager Trade Finder 0.2.0` |
| Release channel | Beta (first public release; switch to Release once people have used it) |
| Loaders | Fabric |
| Game versions | 26.4.1 |
| Changelog | paste [`versions/0.2.0.md`](versions/0.2.0.md) |
| Dependencies | **Fabric API**: required. **Mod Menu**: optional. **Baritone**: optional (not on Modrinth; leave it out) |

For later releases: bump `mod_version`, build, add `versions/<version>.md`, upload.

## 3. Icon

See the icon note in the Disclosures section first.

## 4. Gallery

Upload in this order; mark the first one **Featured**.

| File | Title | Description |
| --- | --- | --- |
| `gallery/1-trade-found.png` | Trade found | The librarian sells the book you picked, and the mod locked the trade in. |
| `gallery/2-enchantments.png` | Pick enchantments | Every enchantment with the items it goes on, a minimum level and a maximum price. |
| `gallery/3-search-by-item.png` | Search by item | Type "pick" to see everything for a pickaxe. |
| `gallery/4-server-enchantments.png` | Server enchantments | Plugin enchantments are learned from the book's text, or added by name. |
| `gallery/5-settings.png` | Settings | Wait between steps, reroll limit, lectern pickup, turning speed and safety stops. |
| `gallery/6-profiles.png` | Profiles | Save sets of enchantments, load one automatically on a server, share with Copy and Paste. |
| `gallery/7-history.png` | History | Every reroll and what the librarian offered. |
| `gallery/8-mod-menu.png` | Mod Menu | Configure it from Mod Menu. |
| `gallery/9-villager-labels.png` | Villager labels | Every villager's job, level and trades over its head. |
| `gallery/10-villagers-tab.png` | Find a trade | Search a trade or job; matching villagers light up green. |
| `gallery/11-leveling.png` | Leveling villagers up | Trades for XP until the villager offers the trade you want. |
| `gallery/12-storage.png` | Storage chests | Mark chests for the bot, and limit each to the items you choose. |

## 5. External links

| Link | URL |
| --- | --- |
| Source code | https://github.com/PizzaSpark/villager-trade-finder |
| Issue tracker | https://github.com/PizzaSpark/villager-trade-finder/issues |

## 6. Other project settings

- **License**: MIT
- **Environment**: client-side only (works on vanilla servers)
- **Categories**: Utility, Economy (trading)

## 7. Content disclosures

Based on Modrinth's Content Rules and its Content Disclosures help article (as summed up in the workspace CLAUDE.md, 2026-12-18):

| Disclosure | Applies? | Why |
| --- | --- | --- |
| AI-generated code | **Yes** | Most of the mod's code was written with Claude (an AI assistant). |
| AI-generated text | **Yes, if you use these files as-is** | `description.md` and the changelog were drafted by Claude. Rewrite them yourself and this no longer applies. |
| AI-generated assets | **Yes, for the current icon** | The icon is a placeholder drawn by a script Claude wrote. Replace it with your own and this becomes No. The gallery is real in-game screenshots. |
| AI functionality | No | Nothing uses AI while running. |
| Contains Advertisements | No | |
| Contains Paid Features | No | |
| Contains Telemetry | No | The mod makes no network requests of its own. |
| Contains Derivative Content | No | The project began as a fork of another mod, used with its authors' permission. On 2026-12-18 every part was rewritten, so no code, text or art from it is left. |
| Photosensitivity Warning | No | Nothing flashes. |
| External System Interactions | No | It only writes its own config, profile, villager and storage files. |

**Automation:** Modrinth allows automation mods. Its cheat rules ban X-ray, aim or PvP help,
movement hacks (flight, speed, teleporting) and duplication. This mod's walking is normal
walking, and the old "teleport to villager" option has been removed for this reason. The
description says plainly what the mod does on its own and warns that some servers forbid it.

**Icon note:** the current `icon.png` is a **placeholder** drawn by `art/make_icon.py`, a script
Claude wrote. Modrinth rule 6.2 bans icons "created or derived from generative AI output", and that
includes this one, so it can't be the project icon. Draw your own 32×32 pixel-art icon (any pixel
editor, e.g. Aseprite or Pixilart), save it scaled up (512×512) as
`src/main/resources/assets/villager-trade-finder/icon.png`, and use it for Modrinth too. Then
"AI-generated assets" no longer applies.

## 8. Submit for review

Once 1–7 are done. Moderators review it before it's public.

## Regenerating the gallery

```powershell
$env:TRADEFINDER_GALLERY = "1"; .\build.ps1 runClientGameTest; Remove-Item Env:TRADEFINDER_GALLERY
```

Starts the game at 1280×720 with GUI scale 2 and saves `gallery-*` shots in
`build\run\clientGameTest\screenshots\`. Copy the good ones into `gallery/`.
