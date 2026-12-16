"""Writes the finished mod.json from the source mod.json and the mod kit's hooks.json.

Follows building.md, "The finished mod.json", rules 1-7.
  python3 finish_manifest.py <source mod.json> <hooks.json> <out mod.json>
"""
import json
import re
import sys


def target_id(t):
    if t["kind"] == "class":
        raw = t["class"]
    else:
        raw = t["owner"] + "." + t["name"]
    raw = raw.replace("/", ".").replace("$", "_")
    return re.sub(r"[^A-Za-z0-9_.-]", "", raw)


def main(src_path, hooks_path, out_path):
    with open(src_path, encoding="utf-8") as f:
        mod = json.load(f)
    with open(hooks_path, encoding="utf-8") as f:
        kit = json.load(f)

    targets = mod.setdefault("targets", {})
    hooks = mod.setdefault("hooks", [])

    def add_target(t):
        for key, existing in targets.items():
            if existing == t:
                return key
        base = target_id(t)
        key, n = base, 1
        while key in targets:
            n += 1
            key = f"{base}-{n}"
        targets[key] = t
        return key

    for h in kit.get("hooks", []):
        out = {"id": h["id"], "target": add_target(h["target"]), "transform": h["transform"]}
        if "returns" in h:
            out["returns"] = h["returns"]
        if "method_from" in h:
            out["method"] = {"from_target": add_target(h["method_from"])}
            out["body"] = {"template": h["body"]}
        if "match" in h:
            m = h["match"]
            if "target" in m:
                out["match"] = {"opcode": m["opcode"], "target": add_target(m["target"]), "occurrence": m["occurrence"]}
            else:
                out["match"] = {k: m[k] for k in ("opcode", "owner", "name", "descriptor", "occurrence") if k in m}
        out["bridge"] = h["bridge"]
        hooks.append(out)

    hook_classes = kit.get("hook_classes", [])
    if hook_classes:
        if len(hook_classes) != 1:
            sys.exit("more than one hook class: %s" % hook_classes)
        if "helper" in mod and mod["helper"].get("class") != hook_classes[0]:
            sys.exit("source mod.json names another helper class")
        mod["helper"] = {"jar": "helper.jar", "class": hook_classes[0]}

    fields = []
    for fd in kit.get("fields", []):
        o = fd["owner"]
        owner = add_target(o if isinstance(o, dict) else {"kind": "class", "class": o})
        for cls in re.findall(r"L([^;]+);", fd["descriptor"]):
            if not cls.startswith("java/"):
                add_target({"kind": "class", "class": cls})
        fields.append({"id": fd["id"], "owner": owner, "name": fd["name"], "descriptor": fd["descriptor"]})
    if fields:
        mod["fields"] = fields

    access = kit.get("access", [])
    if access:
        mod["opens"] = sorted(add_target(a) for a in access)

    order = ["manifest_version", "mod", "built_against", "helper", "targets", "hooks", "fields", "opens"]
    finished = {k: mod[k] for k in order if k in mod}
    finished.update({k: v for k, v in mod.items() if k not in finished})
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(finished, f, indent=2, ensure_ascii=False)
        f.write("\n")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
