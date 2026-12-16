<p align="center">
  <img src="docs/banner.png" alt="Surveyor">
</p>

<h1 align="center">SURVEYOR IS IN BETA</h1>

<h3 align="center">Join the Discord for the latest releases, updates and bug reports</h3>

<p align="center">
  <a href="https://discord.gg/UHTyzez6r"><img src="https://img.shields.io/badge/JOIN_THE_DISCORD-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Join the Discord" height="60"></a>
</p>

<p align="center">
  Multi Purpose Mining Mod for Hypixel SkyBlock.<br>
  (For now, mainly focused around the Glacite Tunnels!)
</p>

<p align="center">
  <b>Surveyor</b>: <i>A person whose job is to measure and record the details of areas of land</i>
</p>

<p align="center">
  <a href="../../releases"><img src="https://img.shields.io/github/v/release/forenick/surveyor?include_prereleases&label=download&color=e0a526" alt="Download"></a>
  <img src="https://img.shields.io/badge/Minecraft-26.2-5b8731" alt="Minecraft 26.2">
  <img src="https://img.shields.io/badge/Fabric-0.20.1+-dbd0b4" alt="Fabric">
</p>

<p align="center">
  <a href="#the-cool-features"><b>Features</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#install"><b>Install</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#commands-to-know"><b>Commands</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#is-it-safe"><b>Is it safe?</b></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="#bugs-and-ideas"><b>Bugs and ideas</b></a>
</p>

<p align="center">
  <img src="docs/showcase.gif" alt="Journal, stats, calculator, HUD editor and settings">
</p>

## The Cool Features

<table>
<tr>
<td width="50%" valign="top">

<h3><img src="docs/icons/session.png" height="16" alt=""> Shaft tracking</h3>

Saves every shaft automatically:
- shaft type and variant (type 1, type 2, crystal)
- corpses, looted or not, and their loot
- powder, Mayhem buff, cold, campfires and Suspicious Scrap
- mined gems, from your Sacks
- spawn time: mining time in the Dwarven Mines until "WOW!" (breaks count as 40 s max)
- mining efficiency per shaft, with blocks broken, ticks a block, boost and setup time
- title on entry: shaft type, corpses, fossil and Mayhem buff
- fossil waypoint: a box around the shaft's fossil
- chat summary after each shaft

</td>
<td width="50%" valign="top">

<h3><img src="docs/icons/money.png" height="16" alt=""> Real Value's</h3>

- coin value per shaft: mined gems, drops, corpse loot, scrap, crystals and Fossil Essence, minus keys and campfires
- Bazaar, lowest BIN or NPC prices
- each shaft keeps the prices from that day
- sell price, gem tier and Bazaar tax in `/sv settings`

</td>
</tr>
<tr>
<td width="50%" valign="top">

<h3><img src="docs/icons/overview.png" height="16" alt=""> Shaft Journal <code>/sv</code></h3>

- sessions grouped by day: length, shafts, avg spawn, shafts/h, powder, Lapis, coins and coins/h
- every shaft in a session, with its loot and coin breakdown
- sessions start and end automatically (15 min without mining ends one)
- session time pauses while you stand on the Base Camp spawn, `/sv session pause` pauses it anywhere
- `/sv session new` starts a new session
- right-drag over sessions or shafts to add them up, archive old sessions
- right-click a shaft to leave it out of your coins

</td>
<td width="50%" valign="top">

<h3><img src="docs/icons/stats.png" height="16" alt=""> Stats <code>/sv</code> → Stats</h3>

- drop chances per corpse type, from your own corpses
- avg coins per shaft type
- coins/h and avg spawn per session, as bars or a line
- efficiency per shaft type
- personal bests
- range: all time, last 7 days, last 5 sessions or since the last shaft patch

</td>
</tr>
<tr>
<td colspan="2" valign="top">

<h3><img src="docs/icons/calculator.png" height="16" alt=""> Calculator (WIP) <code>/sv</code> → Calculator</h3>

- which gem shafts are worth mining, by Lapis corpses looted, against leaving and spawning the next one
- green to mine, yellow for your call, red to skip, plus Mine from, Campfire and key corpse columns
- every number comes from your own shafts: spawn time, ticks, efficiency, freeze time, corpse odds and more
- type your own numbers to try another setup
- efficiency and route length per shaft layout, past shafts against what the list said
- math screen with every sum behind a cell, Copy puts it on your clipboard
- in a shaft: Mine, Your call or Skip on the entry title, Freeze in, Shaft gain, Campfire gain and Key corpses on the HUD

</td>
</tr>
<tr>
<td colspan="2" valign="top">

<h3>Progression <code>/sv</code> → Progression</h3>

- mining upgrades you don't have: what each adds / h, its price and when it pays back
- what to buy next, each buy valued on top of the ones before it
- consumables and HOTM powder by what they add / h
- reads your gear, pets, HOTM and attributes from the menus you open
- set an upgrade as your goal, with the coins left and time left on the HUD

</td>
</tr>
<tr>
<td colspan="2" valign="top">

<h3><img src="docs/icons/settings.png" height="16" alt=""> HUD <code>/sv</code> → Edit HUD</h3>

- default boxes: session, session profit, spawn timer and current shaft
- add your own boxes and lines: spawn timer, efficiency, shafts/h, powder, coins, drops, shaft pity, corpses, cold, consumable timers, FPS, ping, TPS and more
- periods: this shaft, session, today, per hour or all-time
- colour rules, f.e. spawn timer red above your avg
- snapping, boxes that stick to each other, presets, undo and redo
- custom text with `&` colour codes and `{tags}`
- shaft cooldown, portal despawn countdown, Mining XP and your Mining level past 60
- alerts with your own sounds: pickaxe ability ready, Hold your boost, pity stuck, effects and Will-o'-wisp running out
- Christmas look in December: snow or garland, a snowman and falling snow

</td>
</tr>
</table>

<details>
<summary><b>All screenshots</b> (click to open)</summary>
<br>

| | |
|:-:|:-:|
| <img src="docs/screenshots/overview.png" alt="Overview"><br>Sessions by day | <img src="docs/screenshots/session.png" alt="Session"><br>Session with a shaft opened |
| <img src="docs/screenshots/stats.png" alt="Stats"><br>Stats | <img src="docs/screenshots/stats-line.png" alt="Line charts"><br>Line charts |
| <img src="docs/screenshots/calculator.png" alt="Calculator"><br>Calculator | <img src="docs/screenshots/calculator-cell.png" alt="Calculator cell"><br>How a cell adds up |
| <img src="docs/screenshots/calculator-math.png" alt="Math screen"><br>Math screen | <img src="docs/screenshots/hud-editor.png" alt="HUD editor"><br>Edit HUD |
| <img src="docs/screenshots/settings.png" alt="Settings"><br>Settings | |

</details>

## Install

1. Minecraft 26.2 with [Fabric Loader](https://fabricmc.net/use/) 0.20.1+
2. Put these in your `mods` folder:
   - [Fabric API](https://modrinth.com/mod/fabric-api) 0.161.0+
   - [owo-lib](https://modrinth.com/mod/owo-lib) 0.13.1+ for 26.2
   - Surveyor from [Releases](../../releases)
3. Join Hypixel and type `/sv`

Coming from the older private mod ShaftJournal? Remove the old jar. Your data and hotkey will move over automatically.

## Commands to know

| Command | Opens |
| --- | --- |
| `/sv` | journal (`/surveyor` and `/sj` work too) |
| `/sv settings` | settings |
| `/sv hud` | HUD editor |
| `/sv session new` | starts a new session |
| `/sv session pause` | pauses your session |
| `/sv calc` | quick calculator, for sums with your HUD values |
| `/sv bug` or `/sv report` | makes a bug report |

The journal and the quick calculator can also get a hotkey in Controls, under Surveyor.

## More info

### Is it safe?
Surveyor only reads what your game already receives and draws its own screens. It never sends chat, commands,
clicks or packets, and has no ESP or x-ray. The fossil waypoint shows through walls, but its spots come
from Surveyor's own list of shaft layouts, not from the world. The only things it downloads are
prices, from Hypixel's API and a lowest BIN list (EliteSkyblock or hysky.de), and the badge list from this repo.

### Badges
Surveyor's developer, contributors and respected miners get a small badge after their name in chat, the tab list,
nametags and menus. Where it goes is in Settings, Badges.

### Your data
Saved in `.minecraft/skysurveyor/`. Updates keep your old data. BUT, it is never a bad idea to keep a local backup.

Surveyor keeps a week of game logs of your mining (50 MB at most) for bug reports. Names are masked and nothing
leaves your PC unless you send it. You can turn it off in Settings, Bug reports.

### Bugs and ideas
For a bug, make a report in game: `/sv bug`, or Settings, Bug reports, Make a report. Pick what it's about, add a
line if you like and press Save report. A folder opens with the file: send it in a [bug report](../../issues/new/choose)
or a Discord DM to @forenick. You see everything before it's saved, and names are masked.

Settings, Bug reports also checks the usual setup problems for you (tab list widgets, Sacks messages, prices).

Ideas go in a [feature idea](../../issues/new/choose).

### License
[LGPL-3.0](LICENSE). Item IDs come from [NotEnoughUpdates-REPO](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO)
(MIT), see [NOTICE.md](NOTICE.md). Build it with `./gradlew build` (Java 25).

### Credits
Made by [forenick](https://github.com/forenick).

It's coded with help from AI (Claude); I decide what goes in and test every build in-game.
