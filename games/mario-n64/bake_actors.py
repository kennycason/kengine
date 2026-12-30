"""Sample the desktop GLBs for the N64 mesh generator. Python standard library only."""

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
from bake_glb_pose import (bake_pose, read_accessor, read_glb, sample_node_matrices,
                           transform_point, write_float_accessor)


def inner_shell(positions, indices):
    """The black liner is the component reaching the back of the head."""
    links = [set() for _ in positions]
    for a, b, c in zip(*[iter(indices)] * 3):
        links[a].update((b, c))
        links[b].update((c, a))
        links[c].update((a, b))
    pending = [min(indices, key=lambda j: positions[j][2])]
    shell = set()
    while pending:
        vertex = pending.pop()
        if vertex not in shell:
            shell.add(vertex)
            pending.extend(links[vertex] - shell)
    return shell


def geometry(doc, data, matrices, scale, grid=0):
    # Cluster dense, flat-colored primitives separately so facial features survive.
    # Keep the original vertex order on skinned clips to share one index buffer.
    vertices, faces, materials = [], [], []
    for i, node in enumerate(doc["nodes"]):
        if "mesh" not in node:
            continue
        mesh = doc["meshes"][node["mesh"]]
        for part in mesh["primitives"]:
            pbr = doc["materials"][part["material"]]["pbrMetallicRoughness"]
            if pbr not in materials:
                materials.append(pbr)
            material = materials.index(pbr)
            attrs = part["attributes"]
            positions = read_accessor(doc, data, attrs["POSITION"])
            if matrices:
                positions = [transform_point(matrices[i], point) for point in positions]
            indices = [row[0] for row in read_accessor(doc, data, part["indices"])]
            if grid:
                # The black primitive starts with a hidden inner shell. Its
                # triangles poke through the simplified head if kept. Preserve
                # the pupils, brows, eyes and fangs with a finer XY grid.
                black = part["material"] == 3
                detail = part["material"] >= 3
                shell = inner_shell(positions, indices) if black else set()
                indices = [j for j in indices if j not in shell]
                clusters = {}
                for j, xyz in enumerate(positions):
                    if j in shell:
                        continue
                    if detail:
                        x, y, _ = xyz
                        spacing = 4 if black else 6
                        key = (round(x / spacing), round(y / spacing))
                    else:
                        key = tuple(round(x / grid) for x in xyz)
                    clusters.setdefault(key, []).append(j)
                remap = {}
                for ids in clusters.values():
                    for j in ids:
                        remap[j] = len(vertices)
                    vertices.append([round(sum(positions[j][a] for j in ids) * scale / len(ids))
                                     for a in range(3)])
                    if detail:
                        vertices[-1][2] = round(max(positions[j][2] for j in ids) * scale)
                indices = [remap[j] for j in indices]
            else:
                indices = [j + len(vertices) for j in indices]
                uv = read_accessor(doc, data, attrs["TEXCOORD_0"])
                vertices.extend([round(x * scale) for x in xyz] + [round(t * 1024) for t in st]
                                for xyz, st in zip(positions, uv))
            seen = set()
            for a, b, c in zip(*[iter(indices)] * 3):
                key = tuple(sorted((a, b, c)))
                if len(set(key)) == 3 and key not in seen:
                    seen.add(key)
                    faces.append([a, b, c, material])
    floor = min(v[1] for v in vertices)
    for v in vertices:
        v[1] -= floor
    return vertices, sorted(faces, key=lambda f: f[3]), materials


def mario_pose(source, clip, phase):
    doc, data = read_glb(source)
    # The export contains both hair variants. Keep the lower hair and its
    # shared cap seam, tuck the crown inside the hat in bind space before skinning.
    hair, = [m for m in doc["meshes"] if m["name"].startswith("Hair__")]
    cap_hair, = [m for m in doc["meshes"] if m["name"].startswith("CapHair__")]
    hair["primitives"] = []
    index = cap_hair["primitives"][0]["attributes"]["POSITION"]
    points = read_accessor(doc, data, index)
    write_float_accessor(doc, data, index, [
        (x * .66, 126 + (y - 126) * .55, z * .66) if y > 126 else (x, y, z)
        for x, y, z in points
    ])
    name = "Armature|" + clip
    animation, = [a for a in doc["animations"] if a["name"] == name]
    duration = max(doc["accessors"][s["input"]]["max"][0] for s in animation["samplers"])
    bake_pose(doc, data, name, phase * duration)
    return doc, data, geometry(doc, data, None, 46.3)


def write_actor(out, name, samples):
    poses = {}
    for pose, (doc, data, (vertices, faces, materials)) in samples:
        if not poses:
            topology = faces
            palette = materials
        if topology != faces or palette != materials:
            raise ValueError(f"{pose} cannot share {name}'s topology")
        poses[pose] = vertices

    if name == "goomba" and (len(topology) > 256 or len(vertices) > 768 or len(palette) < 6):
        raise ValueError("Goomba must fit the N64 single-draw color batch")
    colors, textures = [], []
    for i, pbr in enumerate(palette):
        rgb = pbr.get("baseColorFactor", [1, 1, 1])[:3]
        colors.append([round(c * 255) for c in rgb])
        if "baseColorTexture" in pbr:
            texture = doc["textures"][pbr["baseColorTexture"]["index"]]
            image = doc["images"][texture["source"]]
            view = doc["bufferViews"][image["bufferView"]]
            start = view.get("byteOffset", 0)
            filename = f"{name}-{i}.png"
            (out / filename).write_bytes(data[start:start + view["byteLength"]])
            textures.append(filename)
    (out / f"{name}.json").write_text(json.dumps(dict(
        poses=poses, triangles=topology, colors=colors, textures=textures)))
    print(f"{name}: {len(poses)} poses, {len(vertices)} vertices, {len(faces)} triangles")


def main(models, out):
    out.mkdir(parents=True, exist_ok=True)
    source = models / "Mario64Animated.glb"
    samples = [("mario-idle", "AreaWait64", 0), ("mario-jump", "Jump", .08),
               ("mario-fall", "Fall", .25), ("mario-crouch", "SquatWait", 0),
               ("mario-pound", "HipDrop", .5)]
    for clip, count in [("Walk", 8), ("Run", 12)]:
        samples.extend((f"mario-{clip.lower()}-{i}", clip, i / count) for i in range(count))
    write_actor(out, "mario", ((key, mario_pose(source, clip, phase)) for key, clip, phase in samples))

    for name, file, scale, grid in [
        ("bowser", "Super Mario 64 Bowser.glb", 24, 0),
        ("goomba", "Animated Goomba Super Mario Bros.glb", 1.55, 17),
    ]:
        doc, data = read_glb(models / file)
        clip = doc.get("animations", [{"samplers": [], "channels": []}])[0]
        matrices = sample_node_matrices(doc, data, clip, 0)
        write_actor(out, name, [(name, (doc, data, geometry(doc, data, matrices, scale, grid)))])


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
