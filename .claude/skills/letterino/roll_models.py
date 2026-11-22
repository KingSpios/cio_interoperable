"""Roll the Letterino models about the z axis (the display's normal) and write the blockstate.

Usage: python -I roll_models.py <repo root>
"""
import json
import sys
from pathlib import Path

root = Path(sys.argv[1])
models = root / "src/main/resources/assets/createinteroperable/models/block"
blockstates = root / "src/main/resources/assets/createinteroperable/blockstates"

# default (rotation 0) texture axes per face, as world vectors: (u direction, v direction)
X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)
def neg(v): return tuple(-a for a in v)
UV = {
    "down": (X, neg(Z)), "up": (X, Z),
    "north": (neg(X), neg(Y)), "south": (X, neg(Y)),
    "west": (Z, neg(Y)), "east": (neg(Z), neg(Y)),
}
NORMAL = {"down": neg(Y), "up": Y, "north": neg(Z), "south": Z, "west": neg(X), "east": X}


def axes(face, rot):
    u, v = UV[face]
    return {0: (u, v), 90: (v, neg(u)), 180: (neg(u), neg(v)), 270: (neg(v), u)}[rot]


def roll(vec):
    """+90 degrees about +z: x -> y, y -> -x (counter-clockwise seen from the front, +z)."""
    x, y, z = vec
    return (-y, x, z)


def roll_point(p):
    x, y, z = p
    return [16 - y, x, z]


def roll_element(e):
    a = roll_point(e["from"])
    b = roll_point(e["to"])
    e = dict(e)
    e["from"] = [min(a[i], b[i]) for i in range(3)]
    e["to"] = [max(a[i], b[i]) for i in range(3)]
    if "rotation" in e:
        r = dict(e["rotation"])
        assert r.get("angle", 0) == 0, "only unrotated elements"
        r["origin"] = roll_point(r["origin"])
        e["rotation"] = r
    faces = {}
    for name, f in e["faces"].items():
        target = next(k for k, n in NORMAL.items() if n == roll(NORMAL[name]))
        u, v = axes(name, f.get("rotation", 0))
        want = (roll(u), roll(v))
        rot = next(r for r in (0, 90, 180, 270) if axes(target, r) == want)
        nf = dict(f)
        nf.pop("rotation", None)
        if rot:
            nf["rotation"] = rot
        faces[target] = nf
    e["faces"] = faces
    return e


bases = {"back": "letterino_north", "middle": "letterino", "front": "letterino_south"}
for base in bases.values():
    src = json.loads((models / f"{base}.json").read_text(encoding="utf-8"))
    elements = src["elements"]
    for quarter in (0, 1, 2, 3):
        if quarter:
            elements = [roll_element(e) for e in elements]
        suffix = f"_roll{quarter * 90}" if quarter else ""
        for plate in (True, False):
            if plate and not quarter:
                continue  # the artist's own file
            out = dict(src)
            out["elements"] = elements if plate else [e for e in elements if e["name"] != "letterno_base"]
            name = f"{base}{suffix}" + ("" if plate else "_noplate")
            (models / f"{name}.json").write_text(json.dumps(out, indent="\t") + "\n", encoding="utf-8")

mounts = {"row": 0, "hanging": 180, "hanging_flipped": 180, "column_up": 90, "column_down": 270,
          "column_up_base_left": 270, "column_down_base_right": 90}
yrot = {"south": 0, "west": 90, "north": 180, "east": 270}
variants = {}
for facing, y in yrot.items():
    for offset, base in bases.items():
        for mount, r in mounts.items():
            for plate in ("true", "false"):
                v = {"model": f"createinteroperable:block/{base}" + (f"_roll{r}" if r else "")
                     + ("" if plate == "true" else "_noplate")}
                if y:
                    v["y"] = y
                variants[f"facing={facing},mount={mount},offset={offset},plate={plate}"] = v
text = json.dumps({"variants": variants}, indent=2) + "\n"
for name in ("letterino", "cpg_letterino"):
    (blockstates / f"{name}.json").write_text(text, encoding="utf-8")
print(len(variants), "variants")
