#!/usr/bin/env python3
"""
Generates the SVG icons of the nodes of the definition of archetypes (awbGui resources
icons/am), redrawn after those of the ADL Workbench: one per kind of node, multiplicity
(occurrences of an object, existence and cardinality of an attribute) and specialisation status
(the colour). The attributes have the icons of BMM properties (bmmUi). Usage: make_aom_icons.py <output directory>
"""
import os
import sys

STATUS_COLOURS = {"added": "#3B7DDD", "redefined": "#E07B24", "inherited": "#8C919B"}
MULTIPLICITIES = ["single_mandatory", "single_optional", "multiple_mandatory", "multiple_optional"]

# the marks of the occurrences of objects, at the top right: 1, ?, +, *
MARKS = {
    "single_mandatory": '<path d="M12.2 2.6 L13.8 1.3 V6.3" stroke-width="1.4"/>',
    "single_optional": '<path d="M11.6 2.6 Q11.8 1.1 13.3 1.1 Q14.9 1.2 14.8 2.6 Q14.7 3.6 13.4 4.1 V4.9" stroke-width="1.3"/>'
                       '<circle cx="13.4" cy="6.4" r="0.7" stroke="none" fill="{c}"/>',
    "multiple_mandatory": '<path d="M13.3 1 V6.4 M10.6 3.7 H16" stroke-width="1.5"/>',
    "multiple_optional": '<path d="M13.3 1 V6.4 M11 2.3 L15.6 5.1 M11 5.1 L15.6 2.3" stroke-width="1.3"/>',
}

HEADER = '<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16" fill="none" stroke-linecap="round" stroke-linejoin="round">'


def tree(c, x=0.0):
    """Three nodes, joined as a tree."""
    return (f'<path d="M{3.5 + x} 6 V13 H{6.5 + x} M{3.5 + x} 9 H{6.5 + x}" stroke="{c}" stroke-width="1.3"/>'
            f'<circle cx="{3.5 + x}" cy="4.3" r="2.2" fill="{c}" stroke="none"/>'
            f'<circle cx="{8.3 + x}" cy="9" r="1.9" fill="{c}" stroke="none"/>'
            f'<circle cx="{8.3 + x}" cy="13" r="1.9" fill="{c}" stroke="none"/>')


def c_complex_object(c, m):
    return tree(c) + mark(c, m)


def c_primitive_object(c, m):
    return f'<circle cx="6" cy="9.5" r="4.6" fill="{c}" stroke="none"/>' + mark(c, m)


def archetype_slot(c, m):
    return (f'<rect x="1.5" y="4" width="9" height="10" rx="1.5" stroke="{c}" stroke-width="1.3" stroke-dasharray="2 1.6"/>'
            f'<circle cx="6" cy="9" r="2" fill="{c}" stroke="none"/>') + mark(c, m)


def c_archetype_root(c, m):
    return (f'<rect x="0.8" y="3.4" width="10.4" height="11.8" rx="1.5" stroke="{c}" stroke-width="1.3"/>'
            f'<path d="M3.6 6.3 V12.2 H6 M3.6 9.2 H6" stroke="{c}" stroke-width="1.1"/>'
            f'<circle cx="3.6" cy="6.3" r="1.4" fill="{c}" stroke="none"/>'
            f'<circle cx="7.6" cy="9.2" r="1.3" fill="{c}" stroke="none"/>'
            f'<circle cx="7.6" cy="12.2" r="1.3" fill="{c}" stroke="none"/>') + mark(c, m)


def c_complex_object_proxy(c, m):
    return (f'<path d="M0.8 11 H4.2 M2.8 9.4 L4.4 11 L2.8 12.6" stroke="{c}" stroke-width="1.2"/>'
            f'<path d="M6.5 7 V13 H8.5 M6.5 10 H8.5" stroke="{c}" stroke-width="1.1"/>'
            f'<circle cx="6.5" cy="6.2" r="1.6" fill="{c}" stroke="none"/>'
            f'<circle cx="9.8" cy="10" r="1.4" fill="{c}" stroke="none"/>'
            f'<circle cx="9.8" cy="13" r="1.4" fill="{c}" stroke="none"/>') + mark(c, m)


def mark(c, m):
    return f'<g stroke="{c}">' + MARKS[m].replace("{c}", c) + '</g>'


KINDS = {
    "c_complex_object": c_complex_object,
    "c_primitive_object": c_primitive_object,
    "archetype_slot": archetype_slot,
    "c_archetype_root": c_archetype_root,
    "c_complex_object_proxy": c_complex_object_proxy,
}

SINGLE = {
    "slot_include": '<path d="M2.5 8.5 L6.3 12.3 L13.5 3.8" stroke="#2E9E4F" stroke-width="2"/>',
    "slot_exclude": '<path d="M3.5 3.5 L12.5 12.5 M12.5 3.5 L3.5 12.5" stroke="#D9383E" stroke-width="2"/>',
}


def write(directory, name, body):
    with open(os.path.join(directory, name + ".svg"), "w") as f:
        f.write(HEADER + "\n" + body + "\n</svg>\n")


def main():
    directory = sys.argv[1]
    os.makedirs(directory, exist_ok=True)
    for kind, draw in KINDS.items():
        for m in MULTIPLICITIES:
            for status, colour in STATUS_COLOURS.items():
                write(directory, f"{kind}-{m}-{status}", draw(colour, m))
    for name, body in SINGLE.items():
        write(directory, name, body)


if __name__ == "__main__":
    main()
