# Third-party notices

Surveyor is licensed under the GNU Lesser General Public License v3.0 only (`LICENSE`), which builds on the GNU General Public License v3.0 (`COPYING`).

## NotEnoughUpdates-REPO

`src/main/resources/skysurveyor/skyblock_items.txt` (item names, SkyBlock IDs and Hypixel model names), `skyblock_heads.txt` (head textures) and `skill_levels.txt` (XP per skill level up to 60, from `constants/leveling.json`), and the pet stats, reforge stats, gem stats and Power recipes in `data/upgrades-3.json` and `upgrades-2.json`, are made from [NotEnoughUpdates-REPO](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO), licensed under the MIT License:

```
MIT License

Copyright (c) 2020 Moulberry

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Kokito's upgrade data

`data/upgrades-3.json` and the older `upgrades-2.json` and `upgrades-1.json` (the upgrades on the Progression tab: their stats per tier, where they count, how to buy or forge them and how to spot them on an item) is built from the upgrade data of Kokito's SkyBlock progression bot, used with permission. Surveyor fixes some of it and values the upgrades with its own model.

## SkyHanni

Mining levels past 60 follow the overflow rule in SkyHanni's `SkillUtil.calculateSkillLevel` ([hannibal002/SkyHanni](https://github.com/hannibal002/SkyHanni), LGPL-2.1). No SkyHanni code is included.
