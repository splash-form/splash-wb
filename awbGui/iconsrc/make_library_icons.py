#!/usr/bin/env python3
"""
Generates the generic SVG icons of the trees of archetype libraries (awbGui resources
icons/library): a package (e.g. EHR, DEMOGRAPHIC of openEHR), as a folder in blue outline; and a
model (the domain at the top of the tree of RM classes, e.g. healthcare), as a folder in yellow
outline, with three nodes joined inside. The package has a lighter variant for dark themes; the
yellow of the model suits both.
Usage: make_library_icons.py <output directory>
"""
import os
import sys

HEADER = '<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 64 64" fill="none" stroke-linecap="round" stroke-linejoin="round">'
FOLDER = 'M5 15 Q5 11 9 11 H24 L30 17 H55 Q59 17 59 21 V53 Q59 57 55 57 H9 Q5 57 5 53 Z'
PACKAGE_COLOUR = '#3B7DDD'
# for dark themes (package_dark.svg)
PACKAGE_DARK_COLOUR = '#8DB2E3'
MODEL_COLOUR = '#E5A800'


def write(directory, name, body):
    with open(os.path.join(directory, name + '.svg'), 'w') as f:
        f.write(HEADER + '\n' + body + '\n</svg>\n')


def main():
    directory = sys.argv[1]
    os.makedirs(directory, exist_ok=True)
    write(directory, 'package', f'<path d="{FOLDER}" stroke="{PACKAGE_COLOUR}" stroke-width="4"/>')
    write(directory, 'package_dark', f'<path d="{FOLDER}" stroke="{PACKAGE_DARK_COLOUR}" stroke-width="4"/>')
    c = MODEL_COLOUR
    write(directory, 'model',
          f'<path d="{FOLDER}" stroke="{c}" stroke-width="4"/>'
          f'<path d="M32 31 L21 42 M32 31 L43 42" stroke="{c}" stroke-width="3"/>'
          f'<ellipse cx="32" cy="27" rx="9" ry="5.5" fill="{c}"/><ellipse cx="20" cy="46" rx="8.5" ry="5" fill="{c}"/><ellipse cx="44" cy="46" rx="8.5" ry="5" fill="{c}"/>')


if __name__ == '__main__':
    main()
