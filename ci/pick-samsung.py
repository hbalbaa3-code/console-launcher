"""Picks real Samsung phones from `gcloud firebase test android models list --format=json`.

Galaxy A-series first (closest to the owner's A56), then the newest Android each supports.
Prints one --device spec per line: model=ID,version=V,locale=en,orientation=portrait
"""
import json, sys

models = json.load(open(sys.argv[1]))
n = max(1, min(3, int(sys.argv[2]) if len(sys.argv) > 2 else 2))

def ok(m):
    return (m.get("brand", "") + m.get("manufacturer", "")).lower().count("samsung") \
        and m.get("form") == "PHYSICAL" \
        and not any("deprecated" in t for t in m.get("tags", [])) \
        and m.get("supportedVersionIds")

def top(m):
    return max(int(v) for v in m["supportedVersionIds"] if v.isdigit())

cands = [m for m in models if ok(m) and top(m) >= 29]
# A-series first, then newest Android, then name for a stable order.
cands.sort(key=lambda m: (not m.get("name", "").lower().replace(" ", "").startswith("galaxya"), -top(m), m.get("name", "")))
picked = []
for m in cands:
    if len(picked) == n:
        break
    picked.append(m)
for m in picked:
    print(f"model={m['id']},version={top(m)},locale=en,orientation=portrait")
if not picked:
    sys.exit("no Samsung physical device available")
