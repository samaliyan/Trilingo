"""focused_text.py UI.xml [--center] → prints the text of the focused text field (with --center: its middle as
"x y"), or __NONE__ when there is none."""
import re, sys, xml.etree.ElementTree as ET

def main():
    try:
        root = ET.parse(sys.argv[1]).getroot()
    except Exception:
        print("__NONE__")
        return
    for n in root.iter('node'):
        if n.get('focused') == 'true' and 'EditText' in (n.get('class') or ''):
            if '--center' in sys.argv:
                b = [int(v) for v in re.findall(r'\d+', n.get('bounds') or '')]
                print('%d %d' % ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2) if len(b) == 4 else '__NONE__')
            else:
                print(n.get('text') or '')
            return
    print("__NONE__")

main()
