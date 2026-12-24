#!/usr/bin/env python3
"""Lists calls to system methods, classes and fields that are newer than minSdk. javac does not notice them: it sees only
the newest android.jar. Everything listed must stand behind a check of the Android version.

Usage: tests/api-check.py <api-versions.xml of the SDK platform> [min sdk]     (after ./build.sh)
"""
import collections
import glob
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

xml, low = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 24
classes = {}
for c in ET.parse(xml).getroot().iter("class"):
    since = int(str(c.get("since", "1")).split(".")[0])
    members = {m.get("name"): int(str(m.get("since", since)).split(".")[0]) for m in c if m.tag in ("method", "field")}
    parents = [(m.get("name"), int(str(m.get("since", since)).split(".")[0])) for m in c if m.tag in ("extends", "implements")]
    classes[c.get("name")] = (since, members, parents)


def since(cls, member, seen=()):
    """The first version where the member can be called on this class, itself or through its parents."""
    if cls not in classes or cls in seen:
        return None
    own, members, parents = classes[cls]
    best = max(own, members[member]) if member in members else None
    for p, s in parents:
        r = since(p, member, seen + (cls,))
        if r is not None:
            r = max(r, s, own)
            best = r if best is None else min(best, r)
    return best


found = collections.defaultdict(set)
files = glob.glob("build/classes/com/example/**/*.class", recursive=True)
out = subprocess.run(["javap", "-c", "-p"] + files, capture_output=True, text=True, encoding="utf-8").stdout
where = method = ""
for line in out.splitlines():
    if re.match(r"^\S.*(class|interface|enum) ", line):
        where = re.search(r"(?:class|interface) ([\w.$]+)", line).group(1).split(".")[-1]
    elif re.match(r"^  \S.*\(", line):
        method = line.strip().split("(")[0].split()[-1]
    m = re.search(r"// (?:Interface)?(Method|Field) ([\w/$]+)\.\"?([\w<>$]+)\"?:(\S+)", line)
    if m:
        kind, cls, name, desc = m.groups()
        s = since(cls, name + desc if kind == "Method" else name)
        if s is not None and s > low:
            found[(s, cls, name)].add(where + "." + method)
for (s, cls, name), w in sorted(found.items()):
    print(f"{s}  {cls}.{name}  <- {', '.join(sorted(w))}")
