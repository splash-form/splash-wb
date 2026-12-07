#!/usr/bin/env python3
"""
Generates the SVG icons of archetypes and of the nodes of the trees of archetype libraries
(awbGui resources icons/archetype), redrawn after the PNGs of the ADL Workbench:
- archetypes, templates and template overlays (a disc with A, T or OV), in each compile state: not
  compiled (grey), parsed (orange badge), failed (red badge), valid (green badge with a tick),
  valid with warnings (yellow badge with a tick), valid with errors (of its conversion from an
  original source: red badge with a tick);
- the markers of the tabs of the errors and warnings of an archetype (its validity, its
  conversion): a red or yellow disc with "!";
- the archetype categories (artefact types) of the tree, and the catalogue of archetypes (the tree
  by RM class);
- file system folders, and the file system (the tree by file);
- RM classes and their groups (used only if the RM publishes no icons, see RmIcons);
- slot fillers.
An icon whose colours do not suit dark themes has a variant `<name>_dark.svg`.
Usage: make_archetype_icons.py <output directory>
"""
import os
import sys

HEADER = '<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16" fill="none" stroke-linecap="round" stroke-linejoin="round">'

THEMES = {
    "light": {"ring": "#FFFFFF", "line": "#5F6368", "blue": "#2F57C8", "ov_ring": "#9AA0A6"},
    "dark": {"ring": "#2B2D30", "line": "#B8BCC2", "blue": "#8DB2E3", "ov_ring": "#8C919B"},
}

GREEN = "#2E9E3E"
GREY = "#9AA0A6"
FOLDER_FILL = "#F2C27B"
FOLDER_LINE = "#B07A2A"

# badges of the compile states: (disc colour, tick colour or None)
STATES = {
    "": None,
    "_parsed": ("#FB8C00", None),
    "_parse_failed": ("#E53935", None),
    "_valid": ("#5CC04A", "#FFFFFF"),
    "_warning": ("#F4C20D", "#5A4A00"),
    "_error": ("#E53935", "#FFFFFF"),
}

# the markers of the tabs with errors or warnings: (disc colour, "!" colour)
MARKERS = {
    "status_error": ("#E53935", "#FFFFFF"),
    "status_warning": ("#F4C20D", "#5A4A00"),
}

FOLDER = "M1.5 4 Q1.5 3 2.5 3 H6 L7.5 4.5 H13.5 Q14.5 4.5 14.5 5.5 V12.5 Q14.5 13.5 13.5 13.5 H2.5 Q1.5 13.5 1.5 12.5 Z"


def disc(colour, cx=7, cy=9, r=6.2):
    return f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="{colour}"/>'


def letter_a(cx=7, cy=9, s=1.0, w=1.7):
    return (f'<path d="M{cx - 2.6 * s} {cy + 3.4 * s} L{cx} {cy - 3.6 * s} L{cx + 2.6 * s} {cy + 3.4 * s} '
            f'M{cx - 1.6 * s} {cy + 1 * s} H{cx + 1.6 * s}" stroke="#FFFFFF" stroke-width="{w}"/>')


def letter_t(cx=7, cy=9):
    return f'<path d="M{cx - 3} {cy - 3.4} H{cx + 3} M{cx} {cy - 3.4} V{cy + 3.6}" stroke="#FFFFFF" stroke-width="1.8"/>'


def overlay(t):
    return (f'<circle cx="7" cy="9" r="5.9" stroke="{t["ov_ring"]}" stroke-width="1.1"/>'
            f'<ellipse cx="4.9" cy="9.2" rx="1.6" ry="2.5" stroke="{t["blue"]}" stroke-width="1.3"/>'
            f'<path d="M7.6 6.7 L9.2 11.7 L10.8 6.7" stroke="{t["blue"]}" stroke-width="1.3"/>')


def badge(state, t):
    if STATES[state] is None:
        return ""
    colour, tick = STATES[state]
    result = f'<circle cx="12.3" cy="3.7" r="3.3" fill="{colour}" stroke="{t["ring"]}" stroke-width="1"/>'
    if tick:
        result += f'<path d="M10.8 3.8 L11.9 4.9 L13.9 2.6" stroke="{tick}" stroke-width="1.2"/>'
    return result


def archetype(kind, state, t):
    colour = GREY if state == "" else GREEN
    if kind == "archetype":
        return disc(colour) + letter_a() + badge(state, t)
    if kind == "template":
        return disc(colour) + letter_t() + badge(state, t)
    return overlay(t) + badge(state, t)


def small_archetype(cx, cy):
    return disc(GREEN, cx, cy, 3.6) + letter_a(cx, cy, 0.58, 1.2)


def category(t):
    """An artefact type (archetypes, templates...) of the tree: a folder with an archetype."""
    return f'<path d="{FOLDER}" stroke="{t["line"]}" stroke-width="1.1"/>' + small_archetype(8, 9.3)


def catalog(t):
    """The catalogue of archetypes, by RM class: a box of archetypes."""
    return (f'<rect x="1.5" y="1.5" width="13" height="13" rx="1.5" stroke="{t["line"]}" stroke-width="1.1"/>'
            + small_archetype(8, 8))


def folder(_t):
    return f'<path d="{FOLDER}" fill="{FOLDER_FILL}" stroke="{FOLDER_LINE}" stroke-width="1"/>'


def model(t):
    return (f'<path d="{FOLDER}" stroke="{t["blue"]}" stroke-width="1.1"/>'
            f'<path d="M5 11.5 V6.8 L8 10 L11 6.8 V11.5" stroke="{t["blue"]}" stroke-width="1.3"/>')


def model_group(t):
    return f'<path d="{FOLDER}" stroke="{t["blue"]}" stroke-width="1.1"/>'


def slot_fillers(t):
    c = t["blue"]
    return (f'<path d="M13.5 2 H2 V14 H13.5" stroke="{c}" stroke-width="1.3"/>'
            f'<path d="M5.6 5.6 Q5.7 3.8 7.8 3.8 Q10 3.9 9.9 5.7 Q9.8 7 8 7.7 V9.2" stroke="{c}" stroke-width="1.4"/>'
            f'<circle cx="8" cy="11.6" r="0.9" fill="{c}"/>')


def marker(name, t):
    colour, mark = MARKERS[name]
    return (f'<circle cx="8" cy="8" r="6" fill="{colour}" stroke="{t["ring"]}" stroke-width="1"/>'
            f'<path d="M8 4.6 V8.8" stroke="{mark}" stroke-width="1.8"/><circle cx="8" cy="11.2" r="1" fill="{mark}"/>')


def icons(t):
    result = {}
    for kind in ["archetype", "template", "template_overlay"]:
        for state in STATES:
            result[kind + state] = archetype(kind, state, t)
    result.update({
        "archetype_category": category(t),
        "archetype_catalog": catalog(t),
        "file_folder": folder(t),
        "file_system": folder(t),
        "model": model(t),
        "model_group": model_group(t),
        "slot_fillers": slot_fillers(t),
    })
    for name in MARKERS:
        result[name] = marker(name, t)
    return result


def write(directory, name, body):
    with open(os.path.join(directory, name + ".svg"), "w") as f:
        f.write(HEADER + "\n" + body + "\n</svg>\n")


def main():
    directory = sys.argv[1]
    os.makedirs(directory, exist_ok=True)
    light = icons(THEMES["light"])
    dark = icons(THEMES["dark"])
    for name, body in light.items():
        write(directory, name, body)
        if dark[name] != body:
            write(directory, name + "_dark", dark[name])


if __name__ == "__main__":
    main()
