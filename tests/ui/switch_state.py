"""switch_state.py UI.xml LABEL
Prints "true" or "false": whether the switch for LABEL is on (the Switch whose content-desc is LABEL, else the
first Switch after the text LABEL); nothing when there is none on the screen."""
import sys, xml.etree.ElementTree as ET

def main():
    path, label = sys.argv[1], sys.argv[2]
    try:
        nodes = list(ET.parse(path).getroot().iter('node'))
    except Exception:
        return
    switch = lambda n: 'Switch' in (n.get('class') or '')
    for n in nodes:
        if switch(n) and n.get('content-desc') == label:
            print(n.get('checked'))
            return
    seen = False
    for n in nodes:
        if n.get('text') == label:
            seen = True
        elif seen and switch(n):
            print(n.get('checked'))
            return

main()
