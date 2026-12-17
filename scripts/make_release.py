"""Packages a built Patchbay mod into a release ZIP with src/, build.json, uses.tsv, and SHA256SUMS.txt.

Usage:
  python3 -I scripts/make_release.py <mod_dir> <out_dir> <bitwig_jar> <releases_dir>
"""
import hashlib
import json
import os
import re
import shutil
import struct
import sys
import tempfile
import zipfile
from pathlib import Path


def parse_class(data):
    """Returns (this_cls, super_cls, interfaces, fields_set, methods_set, cp_classes, cp_members)."""
    if data[:4] != b"\xCA\xFE\xBA\xBE":
        raise ValueError("not a class file")
    off = 8
    cp_count = struct.unpack_from(">H", data, off)[0]
    off += 2
    cp = [None] * cp_count
    i = 1
    while i < cp_count:
        tag = data[off]
        off += 1
        if tag == 1:
            ln = struct.unpack_from(">H", data, off)[0]
            off += 2
            cp[i] = (1, data[off:off + ln].decode("utf-8", "replace"))
            off += ln
        elif tag in (3, 4):
            cp[i] = (tag, struct.unpack_from(">I", data, off)[0])
            off += 4
        elif tag in (5, 6):
            cp[i] = (tag, struct.unpack_from(">Q", data, off)[0])
            off += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, struct.unpack_from(">H", data, off)[0])
            off += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            cp[i] = (tag, struct.unpack_from(">HH", data, off))
            off += 4
        elif tag == 15:
            cp[i] = (tag, struct.unpack_from(">BH", data, off))
            off += 3
        else:
            raise ValueError(f"unknown constant pool tag {tag}")
        i += 1

    def utf(idx):
        return cp[idx][1] if idx else ""

    def cls_name(idx):
        if not idx:
            return None
        name = utf(cp[idx][1])
        if name.startswith("["):
            return None
        return name

    cp_classes = set()
    cp_members = []
    for entry in cp[1:]:
        if entry is None:
            continue
        tag, val = entry
        if tag == 7:
            name = utf(val)
            for m in re.findall(r"L([^;]+);", name) if name.startswith("[") else [name]:
                cp_classes.add(m)
        elif tag in (9, 10, 11):
            owner_raw = utf(cp[val[0]][1])
            if owner_raw.startswith("["):
                for m in re.findall(r"L([^;]+);", owner_raw):
                    cp_classes.add(m)
                continue
            nt = cp[val[1]][1]
            mname, mdesc = utf(nt[0]), utf(nt[1])
            kind = "F" if tag == 9 else "M"
            cp_members.append((kind, owner_raw, mname, mdesc))
            cp_classes.add(owner_raw)
            for m in re.findall(r"L([^;]+);", mdesc):
                cp_classes.add(m)
        elif tag == 12:
            mdesc = utf(val[1])
            for m in re.findall(r"L([^;]+);", mdesc):
                cp_classes.add(m)

    _, this_c, super_c, ifc_count = struct.unpack_from(">HHHH", data, off)
    off += 8
    interfaces = [cls_name(struct.unpack_from(">H", data, off + 2 * k)[0]) for k in range(ifc_count)]
    off += 2 * ifc_count

    fields = set()
    fc = struct.unpack_from(">H", data, off)[0]
    off += 2
    for _ in range(fc):
        _, fn, fd, fac = struct.unpack_from(">HHHH", data, off)
        off += 8
        fields.add((utf(fn), utf(fd)))
        for _ in range(fac):
            al = struct.unpack_from(">I", data, off + 2)[0]
            off += 6 + al

    methods = set()
    mc = struct.unpack_from(">H", data, off)[0]
    off += 2
    for _ in range(mc):
        _, mn, md, mac = struct.unpack_from(">HHHH", data, off)
        off += 8
        methods.add((utf(mn), utf(md)))
        for _ in range(mac):
            al = struct.unpack_from(">I", data, off + 2)[0]
            off += 6 + al

    return cls_name(this_c), cls_name(super_c), [i for i in interfaces if i], fields, methods, cp_classes, cp_members


def generate_uses_tsv(helper_jar, bitwig_jar):
    with zipfile.ZipFile(bitwig_jar) as bz:
        bitwig_classes = {
            n[:-6] for n in bz.namelist()
            if n.endswith(".class") and not n.startswith("META-INF/")
        }
        class_cache = {}

        def load_bw(cls):
            if cls not in class_cache:
                _, sup, ifcs, flds, mths, _, _ = parse_class(bz.read(cls + ".class"))
                class_cache[cls] = (sup, ifcs, flds, mths)
            return class_cache[cls]

        def declaring_class(kind, owner, name, desc):
            queue = [owner]
            seen = set()
            saw_external = False
            while queue:
                c = queue.pop(0)
                if not c or c in seen:
                    continue
                seen.add(c)
                if c not in bitwig_classes:
                    saw_external = True
                    continue
                sup, ifcs, flds, mths = load_bw(c)
                members = flds if kind == "F" else mths
                if (name, desc) in members:
                    return c
                if sup:
                    queue.append(sup)
                queue.extend(ifcs)
            return "-" if saw_external else "?"

        used_classes = set()
        used_members = set()
        with zipfile.ZipFile(helper_jar) as hz:
            for entry in hz.namelist():
                if not entry.endswith(".class"):
                    continue
                _, sup, ifcs, _, _, cp_classes, cp_members = parse_class(hz.read(entry))
                for c in cp_classes:
                    if c in bitwig_classes:
                        used_classes.add(c)
                if sup and sup in bitwig_classes:
                    used_classes.add(sup)
                for ifc in ifcs:
                    if ifc in bitwig_classes:
                        used_classes.add(ifc)
                for kind, owner, name, desc in cp_members:
                    if owner not in bitwig_classes:
                        continue
                    decl = declaring_class(kind, owner, name, desc)
                    if decl == "?":
                        raise SystemExit(f"unresolved Bitwig member in uses.tsv: {kind} {owner}.{name}{desc}")
                    if decl != "-":
                        used_classes.add(decl)
                    used_members.add((kind, owner, name, desc, decl))

    lines = [f"C\t{c}" for c in sorted(used_classes)]
    lines.extend(f"{k}\t{o}\t{n}\t{d}\t{decl}" for k, o, n, d, decl in sorted(used_members))
    return "\n".join(lines) + ("\n" if lines else "")


def copy_clean_tree(src, dst):
    for root, dirs, files in os.walk(src):
        dirs[:] = sorted(d for d in dirs if d != "__MACOSX")
        rel_root = Path(root).relative_to(src)
        (dst / rel_root).mkdir(parents=True, exist_ok=True)
        for f in sorted(files):
            if f == ".DS_Store":
                continue
            shutil.copy2(Path(root) / f, dst / rel_root / f)


def validate_zip(zip_path, mod_id):
    seen_lower = set()
    top = None
    has_manifest = False
    with zipfile.ZipFile(zip_path, "r") as z:
        infos = z.infolist()
        if not infos:
            raise SystemExit("release ZIP is empty")
        for info in infos:
            name = info.filename
            if not name or name.startswith("/") or "\\" in name or ":" in name:
                raise SystemExit(f"unsafe ZIP path: {name}")
            parts = name.rstrip("/").split("/")
            if any(p in ("", ".", "..") for p in parts):
                raise SystemExit(f"unsafe ZIP path component: {name}")
            if top is None:
                top = parts[0]
            elif top != parts[0]:
                raise SystemExit(f"multiple top folders in ZIP: {top}, {parts[0]}")
            if len(parts) == 1 and not info.is_dir():
                raise SystemExit(f"file outside top folder: {name}")
            if name.lower() in seen_lower:
                raise SystemExit(f"case-colliding ZIP entry: {name}")
            seen_lower.add(name.lower())
            if parts[0] == "dev" or (len(parts) > 1 and parts[1] == "dev"):
                raise SystemExit(f"dev directory must not be shipped: {name}")
            if name.endswith(".class"):
                raise SystemExit(f"loose .class file must not be shipped: {name}")
            if name == f"{mod_id}/mod.json":
                data = json.loads(z.read(info).decode("utf-8"))
                if data.get("mod", {}).get("id") != mod_id:
                    raise SystemExit("mod.json mod.id mismatch in ZIP")
                has_manifest = True
    if top != mod_id or not has_manifest:
        raise SystemExit(f"invalid release ZIP structure (top={top}, has_manifest={has_manifest})")


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    mod_dir, out_dir, bitwig_jar, releases_dir = (Path(p) for p in sys.argv[1:])
    manifest = json.loads((out_dir / "mod.json").read_text(encoding="utf-8"))
    mod_id = manifest["mod"]["id"]
    version = manifest["mod"]["version"]
    author = manifest["mod"].get("author", "")
    if "devtest" in mod_id:
        sys.exit(f"refusing to package dev-only mod: {mod_id}")
    if not author or author == "TBD":
        sys.exit(f"refusing to release with unfinished mod.author: {author!r}")

    releases_dir.mkdir(parents=True, exist_ok=True)
    zip_path = releases_dir / f"{mod_id}-{version}.zip"

    with tempfile.TemporaryDirectory(prefix="patchbay-release-") as tmp:
        stage = Path(tmp) / mod_id
        copy_clean_tree(out_dir, stage)
        copy_clean_tree(mod_dir / "src", stage / "src")
        shutil.copy2(mod_dir / "build.json", stage / "build.json")
        if (mod_dir / "LICENSE").is_file():
            shutil.copy2(mod_dir / "LICENSE", stage / "LICENSE")

        helper_jar = stage / "helper.jar"
        if helper_jar.is_file():
            uses = generate_uses_tsv(helper_jar, bitwig_jar)
            (stage / "uses.tsv").write_text(uses, encoding="utf-8")

        sums = []
        for p in sorted(stage.rglob("*")):
            if not p.is_file():
                continue
            rel = p.relative_to(stage).as_posix()
            if rel in ("SHA256SUMS.txt", "build.json") or rel.startswith("src/"):
                continue
            digest = hashlib.sha256(p.read_bytes()).hexdigest()
            sums.append(f"{digest}  {rel}")
        (stage / "SHA256SUMS.txt").write_text("\n".join(sums) + "\n", encoding="utf-8")

        with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as z:
            for p in sorted(stage.rglob("*")):
                arc = f"{mod_id}/{p.relative_to(stage).as_posix()}"
                if p.is_dir():
                    z.write(p, arc + "/")
                else:
                    z.write(p, arc)

    validate_zip(zip_path, mod_id)
    print(f"RELEASE_OK {zip_path}")


if __name__ == "__main__":
    main()
