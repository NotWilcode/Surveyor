# Corpse candidate locations

`index.json` lists the per-layout JSON files loaded by Surveyor. Each file is an array of waypoints with integer `x`, `y`, and `z` coordinates. An empty file means no candidate locations are known for that layout.

The filename is matched to the shaft ID from the scoreboard using the shaft names in `shaft_types.txt`. For legacy names, `Crystal.json` maps to `JASP_C`, `Fairy1.json` to `FAIR_1`, and `Little1.json` to `LITT_1`.
