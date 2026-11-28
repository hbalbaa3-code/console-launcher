"""Turns the gcloud Robo output (progress text + a JSON outcome list) into a short report."""
import json, re, sys

text = open(sys.argv[1], errors="replace").read()
rows = []
start = text.find("[\n")
if start >= 0:
    try:
        rows = json.loads(text[start:text.rfind("]") + 1])
    except ValueError:
        rows = []
print("# Firebase Robo report (real devices)\n")
link = re.search(r"https://console\.firebase\.google\.com/\S+", text)
if link:
    print(f"- Firebase console: {link.group(0).rstrip('].')}")
print()
print("| Device | Outcome | Details |")
print("|---|---|---|")
for r in rows:
    print(f"| {r.get('axis_value', '?')} | {r.get('outcome', '?')} | {r.get('test_details', '')} |")
if not rows:
    print("| — | no result | see gcloud.txt |")
