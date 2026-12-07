"""focused_text.py UI.xml → prints the text of the focused text field, or __NONE__ when there is none."""
import sys, xml.etree.ElementTree as ET

def main():
    try:
        root = ET.parse(sys.argv[1]).getroot()
    except Exception:
        print("__NONE__")
        return
    for n in root.iter('node'):
        if n.get('focused') == 'true' and 'EditText' in (n.get('class') or ''):
            print(n.get('text') or '')
            return
    print("__NONE__")

main()
