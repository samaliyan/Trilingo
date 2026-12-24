"""check_layout.py UI.xml PACKAGE
Fails (exit 1) when two visible texts of the app overlap, a button lies over a text or another button, a text sticks out of
the screen, buttons of one row stand at different heights (the lower one is then cut off by its row), or the dump cannot be read (nothing was checked then)."""
import re, sys, xml.etree.ElementTree as ET


def rect(n):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', n.get('bounds', ''))
    return tuple(map(int, m.groups())) if m else None


def over(a, b):
    """More than a rounding error of one on the other."""
    return min(a[2], b[2]) - max(a[0], b[0]) > 3 and min(a[3], b[3]) - max(a[1], b[1]) > 3


def name(n):
    return (n.get('text') or '').strip() or (n.get('content-desc') or '').strip()


def main():
    path, pkg = sys.argv[1], sys.argv[2]
    try:
        root = ET.parse(path).getroot()
    except Exception as e:
        print(f"  NO DUMP, not checked: {path}: {e}")
        return 1
    screen = None
    # (node, its place, the numbers of the nodes around it)
    nodes = []

    def walk(n, around):
        i = len(nodes)
        nodes.append((n, rect(n), around))
        for c in n:
            walk(c, around + (i,))

    walk(root, ())
    for n, r, _ in nodes:
        if r and (screen is None or (r[2] - r[0]) * (r[3] - r[1]) > (screen[2] - screen[0]) * (screen[3] - screen[1])):
            screen = r

    def ours(n, r):
        # Only the app's own views: Android's built-in widgets (date/time pickers…) have "android:id/…" IDs.
        # The Undo bar floats over the list on purpose (like a snackbar), for some seconds.
        rid = n.get('resource-id') or ''
        return r and n.get('package') == pkg and not rid.startswith('android:id/') and not rid.endswith(('/undo_text', '/undo_button'))

    seen = [(i, n, r, a) for i, (n, r, a) in enumerate(nodes) if ours(n, r)]
    texts = [x for x in seen if (x[1].get('text') or '').strip()]
    # what can be tapped and says what it is; a row that holds others is no button lying over them
    buttons = [x for x in seen if x[1].get('clickable') == 'true' and name(x[1])]
    bad = 0
    for k, (i, n, a, around) in enumerate(texts):
        if screen and (a[0] < screen[0] - 2 or a[2] > screen[2] + 2):
            print(f"  OUTSIDE SCREEN: '{n.get('text')}' {a}")
            bad += 1
        for j, m, b, _ in texts[k + 1:]:
            if over(a, b):
                print(f"  OVERLAP: '{n.get('text')}' {a}  with  '{m.get('text')}' {b}")
                bad += 1
    told = set()
    for i, n, a, around in buttons:
        for j, m, b, about in texts + buttons:
            both_texts = (n.get('text') or '').strip() and (m.get('text') or '').strip()
            if i == j or i in about or j in around or both_texts or (j, i) in told or (i, j) in told or not over(a, b):
                continue
            told.add((i, j))
            print(f"  BUTTON OVER: '{name(n)}' {a}  with  '{name(m)}' {b}")
            bad += 1
    # two chips side by side in one row (the chosen one cannot be tapped), the one at its top, the other lower and down to its very end: not centred, cut off
    for k, (i, n, a, around) in enumerate(texts):
        for j, m, b, about in texts[k + 1:]:
            if not around or around != about or 'true' not in (n.get('clickable'), m.get('clickable')) or min(a[2], b[2]) - max(a[0], b[0]) > 3 or min(a[3], b[3]) - max(a[1], b[1]) <= 3:
                continue
            row, up, low = nodes[around[-1]][1], min(a, b, key=lambda r: r[1]), max(a, b, key=lambda r: r[1])
            if row and low[1] - up[1] > 3 and up[1] == row[1] and low[3] == row[3] and abs(low[1] + low[3] - up[1] - up[3]) > 6:
                print(f"  NOT IN LINE: '{name(n)}' {a}  with  '{name(m)}' {b}")
                bad += 1
    return 1 if bad else 0


sys.exit(main())
