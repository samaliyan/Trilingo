"""find_node.py UI.xml LABEL [REGEX] [left:N]
Prints "x y" (centre) of the first node whose text or content-desc equals LABEL (or matches REGEX);
LABEL "@id/NAME" (no REGEX): the first node whose resource-id ends in ":id/NAME" (a view of the app's widget,
whose host view on the home screen may carry the same words as one of its views);
with left:N, N pixels right of the node's left edge instead of its centre (a word at the start of a text);
with top:N (after left:N), N pixels below the node's top instead of its middle (the first line of a paragraph)."""
import re, sys, xml.etree.ElementTree as ET

def main():
    path, label = sys.argv[1], sys.argv[2]
    rx = re.compile(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3] else None
    try:
        root = ET.parse(path).getroot()
    except Exception:
        return
    rid = label[4:] if label.startswith('@id/') and not rx else None
    for n in root.iter('node'):
        if rid:
            ok = (n.get('resource-id') or '').endswith(':id/' + rid)
        else:
            vals = [n.get('text') or '', n.get('content-desc') or '']
            ok = any((rx.search(v) if rx else v == label) for v in vals if v)
        if ok:
            m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                if x2 > x1 and y2 > y1:
                    left = sys.argv[4] if len(sys.argv) > 4 and sys.argv[4].startswith('left:') else None
                    x = min(x2 - 1, x1 + int(left[5:])) if left else (x1 + x2) // 2
                    top = sys.argv[5] if len(sys.argv) > 5 and sys.argv[5].startswith('top:') else None
                    y = min(y2 - 1, y1 + int(top[4:])) if top else (y1 + y2) // 2
                    print(x, y)
                    return

main()
