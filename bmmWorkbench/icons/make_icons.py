"""Generate the BMM workbench icons (16x16 SVG) into <out>/bmm, and the tool icons into <out>/tools.

The BMM icons are named after BmmEntity.entityCategory / BmmFeature.entityCategory (e.g.
"BmmClass-abstract", "BmmProperty-single_optional"); see BmmIcons.kt for how a category finds its icon.
Coloured icons are one file; single-colour icons get a <name>_dark.svg variant (IntelliJ convention).
The tool icons are recoloured from the Material Symbols originals in material/ (Apache 2.0).

Usage: python3 make_icons.py [<out dir>]
<out dir> defaults to src/main/resources/icons of this module. Existing icons are overwritten.
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "src", "main", "resources", "icons")
MATERIAL = os.path.join(HERE, "material")

# ---- palette ----

CLASS_COLOURS = {          # (fill, stroke) by class axes
    "": ("#3B7DDD", "#2257A8"),
    "-abstract": ("#9CCBF5", "#3B7DDD"),
    "-builtin": ("#6F7B89", "#47515C"),
    "-abstract-builtin": ("#C3CBD4", "#6F7B89"),
}
BOX_STROKE = {"": "#1E3A66", "-abstract": "#1E3A66", "-builtin": "#3B4450", "-abstract-builtin": "#3B4450"}

# single-colour icons: (light theme, dark theme), as IntelliJ's icon greys
MONO_STRONG = ("#3C3F45", "#DFE1E5")
MONO_WEAK = ("#A8ADBD", "#6F737A")
MONO_TOOL = ("#6C707E", "#CED0D6")
BACKGROUND = ("#FFFFFF", "#2B2D30")   # (light theme, dark theme) backgrounds, as halos


def svg(body: str) -> str:
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 16 16" '
            'fill="none" stroke-linecap="round" stroke-linejoin="round">\n' + body + '\n</svg>\n')


def write(directory: str, name: str, content: str) -> None:
    os.makedirs(directory, exist_ok=True)
    with open(os.path.join(directory, name + ".svg"), "w") as f:
        f.write(content)


def write_mono(directory: str, name: str, body_for) -> None:
    """A single-colour icon: body_for(strong, weak) gives its body in the given colours."""
    write(directory, name, svg(body_for(MONO_STRONG[0], MONO_WEAK[0])))
    write(directory, name + "_dark", svg(body_for(MONO_STRONG[1], MONO_WEAK[1])))


# ---- classes ----

def oval(cx, cy, rx, ry, fill, stroke):
    return f'<ellipse cx="{cx}" cy="{cy}" rx="{rx}" ry="{ry}" fill="{fill}" stroke="{stroke}" stroke-width="1"/>'


def brackets(stroke, halo):
    """Angle brackets "<>" (generic class), on a halo of the background colour, so they stand out against the oval."""
    shape = 'M9.1 0.9 L6.2 4.3 L9.1 7.7 M12.9 0.9 L15.8 4.3 L12.9 7.7'
    return (f'<path d="{shape}" stroke="{halo}" stroke-width="2.8"/>'
            f'<path d="{shape}" stroke="{stroke}" stroke-width="1.5"/>')


def box(stroke):
    """A box with lines (container class)."""
    return (f'<rect x="7.3" y="0.8" width="8.2" height="6.8" rx="0.9" fill="#FFFFFF" stroke="{stroke}" stroke-width="1.2"/>'
            f'<path d="M9.5 3.5 H13.5 M9.5 5.5 H13.5" stroke="{stroke}" stroke-width="1"/>')


def classes(d):
    for axes, (fill, stroke) in CLASS_COLOURS.items():
        write(d, "BmmClass" + axes, svg(oval(8, 8.5, 7, 5.3, fill, stroke)))
        # the brackets are drawn in the theme's foreground colour: a variant for each theme
        write(d, "BmmGenericClass" + axes, svg(oval(6.8, 10.4, 6.2, 4.7, fill, stroke) + brackets(BOX_STROKE[axes], BACKGROUND[0])))
        write(d, "BmmGenericClass" + axes + "_dark", svg(oval(6.8, 10.4, 6.2, 4.7, fill, stroke) + brackets(MONO_STRONG[1], BACKGROUND[1])))
        write(d, "BmmContainerClass" + axes, svg(oval(6.8, 10.4, 6.2, 4.7, fill, stroke) + box(BOX_STROKE[axes])))
    # enumeration: a list of literals
    write(d, "BmmEnumeration", svg(
        '<rect x="1.5" y="2.5" width="13" height="11" rx="2" fill="#2E9E6B" stroke="#1F7550" stroke-width="1"/>'
        '<g fill="#FFFFFF"><circle cx="4.6" cy="5.6" r="0.8"/><circle cx="4.6" cy="8" r="0.8"/><circle cx="4.6" cy="10.4" r="0.8"/></g>'
        '<path d="M6.8 5.6 H11.8 M6.8 8 H11.8 M6.8 10.4 H11.8" stroke="#FFFFFF" stroke-width="1.2"/>'))
    # formal generic parameter: T
    write(d, "BmmParameterType", svg(
        '<path d="M3 2.5 H13 V5 H9.3 V13.5 H6.7 V5 H3 Z" fill="#3B7DDD" stroke="#2257A8" stroke-width="0.8"/>'))


# ---- models and packages ----

def containers(d):
    write(d, "BmmModel", svg(
        '<g stroke="#4A3591" stroke-width="0.8">'
        '<path d="M8 1.5 L14 4.5 L8 7.5 L2 4.5 Z" fill="#A994E6"/>'
        '<path d="M2 4.5 L8 7.5 L8 14.5 L2 11.5 Z" fill="#7E64C8"/>'
        '<path d="M8 7.5 L14 4.5 L14 11.5 L8 14.5 Z" fill="#5B43A6"/></g>'))
    write(d, "BmmPackage", svg(
        '<path d="M1.5 4 V12.5 Q1.5 13.5 2.5 13.5 H13.5 Q14.5 13.5 14.5 12.5 V5.5 Q14.5 4.5 13.5 4.5 H7.5 L6 3 H2.5 Q1.5 3 1.5 4 Z" '
        'fill="#E8B04A" stroke="#A8761C" stroke-width="1"/>'
        '<path d="M1.5 6.2 H14.5" stroke="#A8761C" stroke-width="0.8"/>'))


# ---- features ----

def arrow(colour, dashed=False):
    dash = ' stroke-dasharray="2 1.6"' if dashed else ''
    return (f'<path d="M2 8 H12.5" stroke="{colour}" stroke-width="1.6"{dash}/>'
            f'<path d="M9.5 4.5 L13.5 8 L9.5 11.5" stroke="{colour}" stroke-width="1.6"/>')


def fork(colour, dashed=False):
    dash = ' stroke-dasharray="2 1.4"' if dashed else ''
    heads = "".join(f'<path d="M11.2 {y - 1.5} L13.5 {y} L11.2 {y + 1.5}" stroke="{colour}" stroke-width="1.3"/>' for y in (3, 8, 13))
    return (f'<path d="M1.5 8 H6.5" stroke="{colour}" stroke-width="1.5"{dash}/>'
            f'<path d="M6.5 3 V13 M6.5 3 H13 M6.5 8 H13 M6.5 13 H13" stroke="{colour}" stroke-width="1.3"/>' + heads)


def features(d):
    for meta, dashed in (("BmmProperty", False), ("BmmAbstractProperty", True)):
        write_mono(d, f"{meta}-single_mandatory", lambda s, w, dashed=dashed: arrow(s, dashed))
        write_mono(d, f"{meta}-single_optional", lambda s, w, dashed=dashed: arrow(w, dashed))
        write_mono(d, f"{meta}-multiple_mandatory", lambda s, w, dashed=dashed: fork(s, dashed))
        write_mono(d, f"{meta}-multiple_optional", lambda s, w, dashed=dashed: fork(w, dashed))
    write_mono(d, "BmmConstant", lambda s, w: (
        f'<rect x="2.5" y="2.5" width="11" height="11" rx="2" stroke="{s}" stroke-width="1.3"/>'
        f'<path d="M5.2 6.4 H10.8 M5.2 9.6 H10.8" stroke="{s}" stroke-width="1.5"/>'))
    write_mono(d, "BmmSingleton", lambda s, w: (
        f'<circle cx="8" cy="8" r="5.6" stroke="{s}" stroke-width="1.3"/><circle cx="8" cy="8" r="2.2" fill="{s}"/>'))
    write(d, "BmmFunction", svg(
        '<rect x="1.5" y="1.5" width="13" height="13" rx="2.5" fill="#8E6CD8" stroke="#6A4BB5" stroke-width="1"/>'
        '<path d="M10.6 4.3 C9.3 3.6 7.8 4.2 7.8 5.9 V12 M5.6 7.6 H10.2" stroke="#FFFFFF" stroke-width="1.6"/>'))
    write(d, "BmmProcedure", svg(
        '<rect x="1.5" y="1.5" width="13" height="13" rx="2.5" fill="#C0699E" stroke="#974A7A" stroke-width="1"/>'
        '<path d="M6.2 4.8 L11.2 8 L6.2 11.2 Z" fill="#FFFFFF" stroke="#FFFFFF" stroke-width="0.8"/>'))


# ---- tools (Material Symbols, Apache 2.0), recoloured ----

TOOL_ICONS = ["search"]   # names of the Material Symbols originals in material/


def tools(d):
    for name in TOOL_ICONS:
        with open(os.path.join(MATERIAL, name + ".svg")) as f:
            path = re.search(r'<path d="([^"]+)"', f.read()).group(1)
        for suffix, colour in (("", MONO_TOOL[0]), ("_dark", MONO_TOOL[1])):
            write(d, name + suffix,
                  f'<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 -960 960 960">'
                  f'<path fill="{colour}" d="{path}"/></svg>\n')


classes(os.path.join(OUT, "bmm"))
containers(os.path.join(OUT, "bmm"))
features(os.path.join(OUT, "bmm"))
tools(os.path.join(OUT, "tools"))
