#!/usr/bin/env python3
"""
A beépített játék fordítási hibáiból kizárandó számok (CI). A gamegen a játék minden számát `GT.x(sorszám/*azonosító*/, eredeti)`
hívásra cseréli; ahol a Kotlin ezt nem fogadja el (pl. egy Long paraméterbe Int kerülne), ott a számot a forrásban kell hagyni.

Használat: gamegen-exclude.py <gradle-napló> <generált mappa> <exclude.txt>
A naplóból kiszedi a generált játékfájlokra mutató hibákat ("e: file:///…/generated/game/java/…kt:SOR:OSZLOP …"), és a hibás
helyen lévő GT-hívás azonosítóját (ha nem dönthető el: a sor összes azonosítóját) hozzáírja az exclude.txt-hez.
Kilépési kód: 0, ha talált új kizárandó számot; 1, ha nem (akkor a hiba nem a számok cseréjéből jön).
"""
import re
import sys

log_path, gen_dir, exclude_path = sys.argv[1], sys.argv[2].rstrip("/"), sys.argv[3]
log = open(log_path, encoding="utf-8", errors="replace").read()
err_re = re.compile(r"^e: (?:file://)?(\S*?/generated/game/(java/\S+?\.kt)):(\d+):(\d+)\s+(.*)$", re.M)
call_re = re.compile(r"GT\.[fdilg]\(\d+/\*(.*?)\*/")

try:
    known = set(l.strip() for l in open(exclude_path, encoding="utf-8") if l.strip() and not l.startswith("#"))
except FileNotFoundError:
    known = set()

new = []
for m in err_re.finditer(log):
    rel, line, col, msg = m.group(2), int(m.group(3)), int(m.group(4)), m.group(5)
    try:
        src = open(f"{gen_dir}/{rel}", encoding="utf-8").read().split("\n")[line - 1]
    except (OSError, IndexError):
        continue
    calls = []
    for c in call_re.finditer(src):
        # a hívás vége: a hozzá tartozó záró zárójel
        depth, j = 0, c.start()
        while j < len(src):
            if src[j] == "(": depth += 1
            elif src[j] == ")":
                depth -= 1
                if depth == 0: break
            j += 1
        calls.append((c.start() + 1, j + 1, c.group(1)))
    if not calls:
        continue
    inside = [c for c in calls if c[0] <= col <= c[1]]
    ids = [inside[-1][2]] if inside else [c[2] for c in calls]
    for i in ids:
        if i not in known:
            known.add(i)
            new.append(i)
            print(f"kizárva: {i}  ({rel}:{line}: {msg[:120]})")

if new:
    with open(exclude_path, "a", encoding="utf-8") as f:
        for i in new: f.write(i + "\n")
    sys.exit(0)
print("nincs új kizárandó szám")
sys.exit(1)
