"""Regenerate the original Sunwing GLB using only the Python standard library."""
import json
import math
from pathlib import Path
import struct
import zlib


def wing(u, v):
    # One 32x32 wing, mirrored by the UVs on the other side of the thorax.
    edge = [26, 29, 30, 31, 31, 31, 31, 30, 30, 29, 28, 27, 26, 24, 22, 20,
            17, 19, 21, 22, 22, 22, 21, 20, 19, 17, 15, 12, 11, 11, 10, 9]
    root = [26, 21, 18, 15, 13, 11, 9, 7, 6, 5, 4, 3, 2, 1, 0, 0,
            0, 0, 0, 1, 1, 2, 2, 3, 4, 5, 6, 7, 7, 8, 8, 9]
    if u < root[v] or u > edge[v]:
        return 0
    ink, gold, red = 0x221947ff, 0xffbc2fff, 0xf55732ff
    white, mint = 0xfff7bbff, 0x4ffff1ff
    for x, y in [(26, 4), (28, 8), (25, 12), (19, 21), (15, 25)]:
        if abs(x-u) + abs(y-v) <= 1:
            return white
    if u < root[v]+2 or u > edge[v]-4 or v in (16, 17):
        return ink
    for x, y, radius in [(18, 10, 5), (11, 22, 4)]:
        d = abs(x-u) + abs(y-v)
        if d <= radius:
            return ink if d >= radius-1 else mint if d else white
    if v < 16 and abs(u + v*2 - 34) < 1.5:
        return red
    return gold if u < 17 or v > 17 else red


def png():
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))
    pixels = b"".join(b"\0" + b"".join(struct.pack(">I", wing(x, y)) for x in range(32)) for y in range(32))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 32, 32, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(pixels, 9)) + chunk(b"IEND", b""))


data = bytearray()
views, accessors = [], []


def view(raw):
    data.extend(b"\0" * (-len(data) % 4))
    views.append(dict(buffer=0, byteOffset=len(data), byteLength=len(raw)))
    data.extend(raw)
    return len(views) - 1


def attribute(rows, kind, fmt="f", bounds=False, **fields):
    raw = b"".join(struct.pack("<" + fmt * len(row), *row) for row in rows)
    if bounds:
        fields.update(min=list(map(min, zip(*rows))), max=list(map(max, zip(*rows))))
    accessors.append(dict(bufferView=view(raw), componentType={"f": 5126, "B": 5121, "H": 5123}[fmt],
                          type=kind, count=len(rows), **fields))
    return len(accessors) - 1


def primitive(positions, bones, indices, material, uv=None):
    attrs = dict(POSITION=attribute(positions, "VEC3", bounds=True),
                 JOINTS_0=attribute([(b, 0, 0, 0) for b in bones], "VEC4", "B"),
                 WEIGHTS_0=attribute([(255, 0, 0, 0)] * len(bones), "VEC4", "B", normalized=True))
    if uv:
        attrs["TEXCOORD_0"] = attribute(uv, "VEC2")
    for accessor in attrs.values():
        views[accessors[accessor]["bufferView"]]["target"] = 34962  # ARRAY_BUFFER
    faces = attribute([(i,) for i in indices], "SCALAR", "H")
    views[accessors[faces]["bufferView"]]["target"] = 34963  # ELEMENT_ARRAY_BUFFER
    return dict(attributes=attrs, indices=faces, material=material)


wings = primitive([(s*x, 0, z) for s in (-1, 1) for x, z in
                   [(0.018, -0.225), (0.358, -0.225), (0.358, 0.225), (0.018, 0.225)]],
                  [1]*4 + [2]*4, [0, 1, 2, 0, 2, 3, 4, 6, 5, 4, 7, 6], 0,
                  [(0, 0), (1, 0), (1, 1), (0, 1)]*2)
body = primitive([(0, 0, -.16), (0, 0, .18), (-.04, 0, -.04), (0, .04, -.04),
                  (.04, 0, -.04), (0, -.04, -.04)], [0]*6,
                 [i for j in range(4) for i in (0, j+2, (j+1)%4+2, 1, (j+1)%4+2, j+2)], 1)
crest = primitive([(0, .048, -.04), (-.026, .019, -.09), (0, .022, -.13), (.026, .019, -.09),
                   (-.008, 0, -.13), (-.085, .032, -.214), (.008, 0, -.13), (.085, .032, -.214)],
                  [0]*8, [0, 1, 2, 0, 2, 3, 1, 4, 5, 3, 7, 6], 2)

pivots = [0, -.018, .018]
inverse = attribute([(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, -x, 0, 0, 1) for x in pivots], "MAT4")
times = attribute([(i/16,) for i in range(5)], "SCALAR", bounds=True)
samplers, channels = [], []


def track(node, path, keys):
    channels.append(dict(sampler=len(samplers), target=dict(node=node, path=path)))
    samplers.append(dict(input=times, output=attribute(keys, "VEC4" if path == "rotation" else "VEC3")))


track(0, "translation", [(0, y, 0) for y in (0, .008, .045, .038, 0)])
for bone, sign in [(1, -1), (2, 1)]:
    angles = [sign * math.radians(a) / 2 for a in (57, 12, -32, 12, 57)]
    track(bone, "rotation", [(0, 0, math.sin(a), math.cos(a)) for a in angles])

tilt = math.radians(25) / 2
model = dict(
    asset=dict(version="2.0", generator="Kengine Sunwing"), scene=0, scenes=[dict(nodes=[0, 3])],
    nodes=[dict(name="Body", children=[1, 2], rotation=[math.sin(tilt), 0, 0, math.cos(tilt)]),
           dict(name="Left", translation=[pivots[1], 0, 0]), dict(name="Right", translation=[pivots[2], 0, 0]),
           dict(mesh=0, skin=0)],
    meshes=[dict(primitives=[wings, body, crest])],
    skins=[dict(joints=[0, 1, 2], inverseBindMatrices=inverse, skeleton=0)],
    animations=[dict(name="Flutter", samplers=samplers, channels=channels)],
    materials=[dict(name="Sunset", doubleSided=True, alphaMode="MASK", pbrMetallicRoughness=dict(baseColorTexture=dict(index=0))),
               dict(name="Ink", doubleSided=True, pbrMetallicRoughness=dict(baseColorFactor=[.016, .009, .063, 1])),
               dict(name="Halo", doubleSided=True, pbrMetallicRoughness=dict(baseColorFactor=[1, .86, .3, 1]))],
    textures=[dict(source=0, sampler=0)], images=[dict(mimeType="image/png", bufferView=view(png()))],
    samplers=[dict(wrapS=33071, wrapT=33071, magFilter=9728, minFilter=9728)],
    buffers=[dict(byteLength=len(data))], bufferViews=views, accessors=accessors)


def chunk(tag, payload, pad):
    payload += pad * (-len(payload) % 4)
    return struct.pack("<I4s", len(payload), tag) + payload


chunks = chunk(b"JSON", json.dumps(model, separators=(",", ":")).encode(), b" ") + chunk(b"BIN\0", data, b"\0")
output = Path(__file__).resolve().parents[1] / "assets" / "sunwing.glb"
output.parent.mkdir(exist_ok=True)
output.write_bytes(struct.pack("<4sII", b"glTF", 2, 12 + len(chunks)) + chunks)
