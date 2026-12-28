"""Writes the models and the block state of the dug graves. Only vanilla textures. Run from the project folder."""
import json, os

BASE = "src/main/resources/assets/playercorpse/"
SIDES = ("north", "south", "west", "east", "up", "down")
MOUNDS = {"dirt": "dirt", "sand": "sand", "red_sand": "red_sand", "gravel": "gravel"}


def box(a, b, texture, turn=None, skip=()):
    out = {"from": a, "to": b, "faces": {s: {"texture": texture} for s in SIDES if s not in skip}}
    for s in SIDES:
        if s in out["faces"] and ((s == "down" and a[1] == 0)):
            out["faces"][s]["cullface"] = "down"
    if turn:
        out["rotation"] = {"origin": [(a[0] + b[0]) / 2, 0, (a[2] + b[2]) / 2], "axis": "y", "angle": turn}
    return out


def stone(style):
    if style == "stone":
        return [box([2, 0, 12], [14, 11, 15], "#stone"), box([3, 11, 12], [13, 12, 15], "#stone"), box([5, 12, 12], [11, 13, 15], "#stone")]
    return [box([3, 0, 12], [13, 8, 14], "#stone"), box([4, 8, 12], [12, 9, 14], "#stone"), box([6, 9, 12], [10, 9.5, 14], "#stone")]


def mound(style, kind):
    if kind == "none":
        return []
    if kind == "stones":
        big = [([1.5, 0, 6.5], [6, 2, 11], 22.5), ([6, 0, 7.5], [10.5, 2.4, 11.8], -22.5), ([10.3, 0, 7], [14.4, 1.8, 11], 45), ([1.4, 0, 1.8], [5.4, 1.7, 5.8], -22.5),
               ([5.5, 0, 1.2], [10, 2.2, 5.2], 22.5), ([10.4, 0, 2], [14.4, 2, 6.2], -22.5), ([4, 0.5, 4.2], [8.2, 3, 8.4], 45), ([8, 0.5, 4], [12, 3.05, 8.2], 22.5)]
        small = [([3, 0, 7.5], [6.5, 1.7, 11], 22.5), ([6.5, 0, 8], [9.8, 2, 11.4], -22.5), ([9.8, 0, 7], [13, 1.6, 10.4], 45),
                 ([3.2, 0, 3.5], [6.6, 1.5, 6.9], -22.5), ([6.6, 0, 3.2], [10, 1.8, 6.4], 22.5), ([9.8, 0, 3.8], [12.8, 1.4, 6.8], -22.5), ([6, 0.5, 5.4], [9.8, 2.5, 8.8], 45)]
        return [box(a, b, "#mound" if i % 3 else "#mound2", t) for i, (a, b, t) in enumerate(big if style == "stone" else small)]
    if style == "stone":
        return [box([1, 0, 1], [15, 1, 12], "#mound"), box([2, 1, 2], [14, 2, 12], "#mound"), box([3.5, 2, 3], [12.5, 3, 11], "#mound")]
    return [box([3, 0, 3], [13, 1, 12], "#mound"), box([4, 1, 4], [12, 2, 12], "#mound"), box([5.5, 2, 5], [10.5, 2.5, 11], "#mound")]


def write(path, data):
    os.makedirs(os.path.dirname(BASE + path), exist_ok=True)
    with open(BASE + path, "w", encoding="utf8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


variants = {"style=cross": {"model": "playercorpse:block/grave_marker"}}
for style in ("stone", "pet"):
    for kind in ["none", *MOUNDS, "stones"]:
        name = f"grave_{style}_{kind}"
        textures = {"stone": "minecraft:block/smooth_stone", "particle": "minecraft:block/smooth_stone"}
        if kind == "stones":
            textures |= {"mound": "minecraft:block/cobblestone", "mound2": "minecraft:block/andesite"}
        elif kind != "none":
            textures["mound"] = "minecraft:block/" + MOUNDS[kind]
        write(f"models/block/{name}.json", {"parent": "minecraft:block/block", "textures": textures, "elements": stone(style) + mound(style, kind)})
        for turn, facing in enumerate(("north", "east", "south", "west")):
            model = {"model": f"playercorpse:block/{name}"}
            if turn:
                model["y"] = turn * 90
            variants[f"facing={facing},mound={kind},style={style}"] = model
write("blockstates/grave_marker.json", {"variants": variants})
