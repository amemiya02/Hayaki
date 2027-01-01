#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Generates Android Foundation palettes from its Material 3 roles and the
pinned iOS Theme definitions, and checks text pairs for WCAG AA contrast and
every Theme's accent against Anki's signals. Exits non-zero, writing nothing,
when a check fails, so CI can run it.

Run from the repository root:  python tools/foundation/generate_colors.py
"""
from copy import deepcopy
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VALUES = ROOT / "docs/redesign/material-3.values.json"
BRAND = ROOT / "docs/brand/themes.json"
OUTPUT = ROOT / "common/android/src/main/res/values/foundation_colors.xml"
THEME_OUTPUT = OUTPUT.with_name("hayaki_themes.xml")
THEMES = ("light", "dark", "black")
# Stand-ins for how Card Content is drawn today; the Redesign does not draw them
CARD_SHEET = {"cardSheet", "onCardSheet", "cardSheetRule"}


def snake(name: str) -> str:
    return re.sub(r"([A-Z])", lambda m: "_" + m.group(1).lower(), name)


def rgb(hex_colour: str) -> list:
    h = hex_colour.lstrip("#")
    return [int(h[i:i + 2], 16) for i in (0, 2, 4)]


def linear_rgb(hex_colour: str) -> list:
    channels = [c / 255 for c in rgb(hex_colour)]
    return [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels]


def luminance(hex_colour: str) -> float:
    linear = linear_rgb(hex_colour)
    return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]


def ratio(a: str, b: str) -> float:
    high, low = sorted((luminance(a), luminance(b)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def tint(colour: str, over: str, alpha: float) -> str:
    f, b = rgb(colour), rgb(over)
    # Match Swift's default rounding for positive sRGB channel values.
    return "#" + "".join("%02X" % int(alpha * x + (1 - alpha) * y + 0.5) for x, y in zip(f, b))


def oklab(hex_colour: str) -> tuple:
    """sRGB to OKLab, which counts lightness, chroma and hue (Björn Ottosson's matrices)."""
    r, g, b = linear_rgb(hex_colour)
    l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ** (1 / 3)
    m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ** (1 / 3)
    s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ** (1 / 3)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)


def oklab_distance(a: str, b: str) -> float:
    return sum((x - y) ** 2 for x, y in zip(oklab(a), oklab(b))) ** 0.5


# docs/redesign/ink-and-signal.md §4.2: the default Theme, re-derived from the icon. Its neutrals are every Theme's
# neutrals (§4.1 rule 5); its accent roles are hand-tuned, so the default Theme keeps them as they are.
REFERENCE = {
    "light": {
        "canvas": "#F3F5F8", "surface": "#FFFFFF", "surface2": "#E9EDF2", "hairline": "#D9DEE6",
        "ink": "#141922", "ink2": "#4A5262", "ink3": "#5F6777",
        "onAccent": "#FFFFFF", "accentSoft": "#E3E8F1", "onAccentSoft": "#1E2B42",
    },
    "dark": {
        "canvas": "#0E1116", "surface": "#171B22", "surface2": "#222833", "hairline": "#2E3440",
        "ink": "#ECEFF4", "ink2": "#B4BBC7", "ink3": "#8D95A3",
        "onAccent": "#172033", "accentSoft": "#2A3242", "onAccentSoft": "#DCE3EE",
    },
    "black": {
        "canvas": "#000000", "surface": "#0E1014", "surface2": "#191C22", "hairline": "#262A31",
        "ink": "#ECEFF4", "ink2": "#B4BBC7", "ink3": "#8D95A3",
        "onAccent": "#172033", "accentSoft": "#20252F", "onAccentSoft": "#DCE3EE",
    },
}

# Material 3's tonal surface roles, set from the neutrals above: `surface` is the canvas, Low is
# the redesign's surface (the Deck list's groups) and High its surface-2 (dialogs, Rating buttons).
# Light containers darken as they rise, dark ones lighten. The canvas alone carries a Theme's tint.
SURFACES = {
    "light": {
        "surfaceVariant": "#E2E7EE",
        "surfaceContainerLowest": "#FFFFFF", "surfaceContainerLow": "#FFFFFF",
        "surfaceContainer": "#EEF1F5", "surfaceContainerHigh": "#E9EDF2",
        "surfaceContainerHighest": "#E2E7EE", "surfaceDim": "#DCE1E8",
        "surfaceBright": "#FFFFFF",
    },
    "dark": {
        "surfaceVariant": "#2E3440",
        "surfaceContainerLowest": "#0A0C10", "surfaceContainerLow": "#171B22",
        "surfaceContainer": "#1C212A", "surfaceContainerHigh": "#222833",
        "surfaceContainerHighest": "#2A303C", "surfaceDim": "#0E1116",
        "surfaceBright": "#2E3440",
    },
    "black": {
        "surfaceVariant": "#262A31",
        "surfaceContainerLowest": "#000000", "surfaceContainerLow": "#0E1014",
        "surfaceContainer": "#14161B", "surfaceContainerHigh": "#191C22",
        "surfaceContainerHighest": "#22262E", "surfaceDim": "#000000",
        "surfaceBright": "#262A31",
    },
}

# docs/redesign/ink-and-signal.md §4.5: accent-soft is the accent at this opacity over the redesign's surface
ACCENT_SOFT = {"light": 0.12, "dark": 0.16, "black": 0.16}
# The accent's lowest distance from a signal (§4.5); the default dark accent is 0.134 from Learning
MIN_SIGNAL_DISTANCE = 0.12
# The pill behind the navigation bar's current destination: the accent at this opacity over the bar (surfaceContainer)
NAV_INDICATOR = 0.14
# A Rating tint is its signal at this opacity over this surface. In Light the surface is white, so the tints stay
# clean: mixed over the grey of surfaceContainerHigh they turn grey themselves.
SIGNAL_TINT = {
    "light": ("surfaceContainerLow", 0.16),
    "dark": ("surfaceContainerHigh", 0.14),
    "black": ("surfaceContainerHigh", 0.14),
}


def canvas_tint(accent: str, default_accent: str, mode: str, opacity: dict) -> str:
    """The canvas, moved from the default Theme's by the difference between the two accents' tints.

    iOS tints its backgrounds with the Theme's accent (`tintOpacity`). The default Theme's canvas is
    §4.2's, tint included, so another Theme's canvas is §4.2's plus the change of tint: the same
    canvas iOS would draw over a neutral base.
    """
    base, a, d = rgb(REFERENCE[mode]["canvas"]), rgb(accent), rgb(default_accent)
    return "#" + "".join("%02X" % max(0, min(255, int(x + opacity[mode] * (y - z) + 0.5))) for x, y, z in zip(base, a, d))


def with_brand_palette(values: dict, palette: dict, opacity: dict, default: dict | None = None) -> dict:
    """The Foundation and Material 3 roles of one Theme; [default] is the default Theme's palette,
    or None when this is the default Theme."""
    result = deepcopy(values)
    fixed = result["materialFixed"]
    for mode in THEMES:
        side = "light" if mode == "light" else "dark"
        reference = REFERENCE[mode]
        accent = palette[side]
        ink, muted, hairline = reference["ink"], reference["ink2"], reference["hairline"]
        if default is None:
            on_accent, soft, on_soft = reference["onAccent"], reference["accentSoft"], reference["onAccentSoft"]
            canvas = reference["canvas"]
        else:
            # Light accents are deep inks, so white reads on them. Dark accents are papers, so
            # on-accent is a dark ink of the Theme's hue: its light accent at half strength over black.
            on_accent = "#FFFFFF" if mode == "light" else tint(palette["light"], "#000000", 0.5)
            soft, on_soft = tint(accent, reference["surface"], ACCENT_SOFT[mode]), ink
            canvas = canvas_tint(accent, default[side], mode, opacity)
        study_canvas = canvas if mode == "black" else palette.get(side + "Canvas", canvas)
        surfaces = dict(SURFACES[mode], surface=canvas)
        result["colour"][mode].update(
            background=canvas, onBackground=ink, onBackgroundMuted=muted, outline=hairline,
            primary=accent, onPrimary=on_accent, emphasis=accent, progressTrack=soft, progressFill=accent,
            navIndicator=tint(accent, surfaces["surfaceContainer"], NAV_INDICATOR),
            studyCanvas=study_canvas,
        )
        inverse = REFERENCE["dark" if mode == "light" else "light"]
        result["material"][mode].update(
            primary=accent, onPrimary=on_accent, primaryContainer=soft, onPrimaryContainer=on_soft,
            secondary=accent, onSecondary=on_accent, secondaryContainer=soft, onSecondaryContainer=on_soft,
            tertiary=accent, onTertiary=on_accent, tertiaryContainer=soft, onTertiaryContainer=on_soft,
            onSurface=ink, onSurfaceVariant=muted,
            # `outline` bounds controls such as text fields, so it is the lowest ink; dividers are hairlines
            outline=reference["ink3"], outlineVariant=hairline,
            inverseSurface=inverse["surface2"], inverseOnSurface=inverse["ink"],
            inversePrimary=palette["dark" if mode == "light" else "light"], **surfaces,
        )
    for role, amount in (("primary", 0.18), ("secondary", 0.11), ("tertiary", 0.18)):
        fixed[role + "Fixed"] = tint(palette["light"], "#FFFFFF", amount)
        fixed[role + "FixedDim"] = tint(palette["light"], "#FFFFFF", amount + 0.13)
        fixed["on" + role.capitalize() + "Fixed"] = "#1D1D1D"
        fixed["on" + role.capitalize() + "FixedVariant"] = "#333333"
    return result


def theme_resources(palettes: dict, default: str) -> str:
    parents = {"light": "Theme_Light", "dark": "Theme_Dark", "black": "Theme_Dark.Black"}
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- SPDX-License-Identifier: GPL-3.0-or-later -->",
        "<!-- Generated by tools/foundation/generate_colors.py from docs/brand/themes.json. -->",
        "<resources>",
    ]
    base = palettes[default]
    for theme, values in palettes.items():
        if theme == default:
            continue
        for mode, parent in parents.items():
            lines.append(f'    <style name="HayakiTheme.{theme.capitalize()}.{mode.capitalize()}" parent="{parent}">')
            for role, value in values["colour"][mode].items():
                if base["colour"][mode][role] != value:
                    lines.append(f'        <item name="foundation{role[0].upper() + role[1:]}">{value}</item>')
            for bucket in (values["material"][mode], values["materialFixed"]):
                reference = base["material"][mode] if bucket is values["material"][mode] else base["materialFixed"]
                for role, value in bucket.items():
                    if reference[role] != value:
                        # The Java Material attributes name the inverse roles in reverse order.
                        name = {
                            "inversePrimary": "colorPrimaryInverse",
                            "inverseSurface": "colorSurfaceInverse",
                            "inverseOnSurface": "colorOnSurfaceInverse",
                        }.get(role, "color" + role[0].upper() + role[1:])
                        lines.append(f'        <item name="{name}">{value}</item>')
            lines.append("    </style>")
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def contrast_failures(values: dict) -> list:
    failures = []
    rules = values["contrast"]
    for theme in THEMES:
        roles, scheme = values["colour"][theme], values["material"][theme]
        pairs = [(fg, bg, 4.5) for fg, bg in rules["text"]] + [(fg, bg, 3.0) for fg, bg in rules["marks"]]
        for fg, bg, need in pairs:
            if ratio(roles[fg], roles[bg]) < need:
                failures.append(f"{theme}: {fg} on {bg} = {ratio(roles[fg], roles[bg]):.2f}")
        # counts sit on a 10% tint of their own colour over the Deck container
        for count in ("countNew", "countLearning", "countDue"):
            pill = tint(roles[count], scheme["surfaceContainerLow"], 0.10)
            if ratio(roles[count], pill) < 4.5:
                failures.append(f"{theme}: {count} on its pill = {ratio(roles[count], pill):.2f}")
        # answer names on the answer buttons
        for answer in ("answerAgain", "answerHard", "answerGood", "answerEasy"):
            if ratio(roles[answer], scheme["surfaceContainerHigh"]) < 4.5:
                failures.append(f"{theme}: {answer} on surfaceContainerHigh")
        # Anki's signals (Signals.kt): the label and the interval on each opaque Rating tint
        signals = values["signals"][theme]
        for signal in ("new", "learning", "due", "hard"):
            tint_colour = signals[signal + "Tint"]
            for label, colour in ((signal, signals[signal]), ("onSurfaceVariant", scheme["onSurfaceVariant"])):
                if ratio(colour, tint_colour) < 4.5:
                    failures.append(f"{theme}: {label} on {signal}Tint = {ratio(colour, tint_colour):.2f}")
            if ratio(signals[signal], roles["background"]) < 4.5:
                failures.append(f"{theme}: signal {signal} on background = {ratio(signals[signal], roles['background']):.2f}")
            surface, opacity = SIGNAL_TINT[theme]
            wanted = tint(signals[signal], scheme[surface], opacity)
            if any(abs(x - y) > 1 for x, y in zip(rgb(tint_colour), rgb(wanted))):
                failures.append(f"{theme}: {signal}Tint {tint_colour} is not {signal} at {opacity:.0%} over {surface}, {wanted}")
        # the XML count and answer roles must say what Compose's signals say
        for role, signal in (("countNew", "new"), ("countLearning", "learning"), ("countDue", "due"),
                             ("answerEasy", "new"), ("answerAgain", "learning"), ("answerGood", "due"),
                             ("answerHard", "hard")):
            if roles[role].upper() != signals[signal].upper():
                failures.append(f"{theme}: {role} {roles[role]} differs from signal {signal} {signals[signal]}")
        for fg, bg in (("onSurfaceVariant", "surfaceContainerHigh"), ("onSurfaceVariant", "surfaceContainerLow"),
                       ("onPrimaryContainer", "primaryContainer"), ("onSecondaryContainer", "secondaryContainer"),
                       ("onSurface", "surfaceContainerLow"), ("primary", "surfaceContainerLow"),
                       ("outline", "surface")):
            if ratio(scheme[fg], scheme[bg]) < 4.5:
                failures.append(f"{theme}: {fg} on {bg} = {ratio(scheme[fg], scheme[bg]):.2f}")
        # the icon of the navigation bar's current destination
        if ratio(scheme["onSurface"], roles["navIndicator"]) < 7:
            failures.append(f"{theme}: onSurface on navIndicator = {ratio(scheme['onSurface'], roles['navIndicator']):.2f}, needs 7")
    return failures


def accent_failures(values: dict) -> list:
    """docs/redesign/ink-and-signal.md §4.5: the accent stays clear of Anki's signals and reads on its own colours."""
    failures = []
    for theme in THEMES:
        roles, scheme, signals = values["colour"][theme], values["material"][theme], values["signals"][theme]
        accent = scheme["primary"]
        for signal in ("new", "learning", "due", "hard"):
            distance = oklab_distance(accent, signals[signal])
            if distance < MIN_SIGNAL_DISTANCE:
                failures.append(f"{theme}: accent {accent} is {distance:.3f} from {signal} {signals[signal]} in OKLab")
        pairs = [(f"on{role.capitalize()}", role, 4.5) for role in ("primary", "secondary", "tertiary")]
        # the accent marks a control on the canvas, including the study canvas a Theme may set
        pairs += [("primary", "surface", 3.0), ("primary", "studyCanvas", 3.0)]
        # accent-soft is a fill under ink
        pairs += [("onSurface", soft, 4.5) for soft in ("primaryContainer", "secondaryContainer", "tertiaryContainer", "progressTrack")]
        # captions and zero counts are muted ink, on any surface
        pairs += [(muted, surface, 4.5) for muted in ("onSurfaceVariant", "onBackgroundMuted")
                  for surface in ("surface", "surfaceVariant", "surfaceDim", "surfaceBright", "surfaceContainerLowest",
                                  "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh",
                                  "surfaceContainerHighest", "studyCanvas")]
        for fg, bg, need in pairs:
            fg_colour, bg_colour = scheme.get(fg, roles.get(fg)), scheme.get(bg, roles.get(bg))
            if ratio(fg_colour, bg_colour) < need:
                failures.append(f"{theme}: {fg} on {bg} = {ratio(fg_colour, bg_colour):.2f}, needs {need}")
    return failures


def resources(values: dict) -> str:
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- SPDX-License-Identifier: GPL-3.0-or-later -->",
        "<!--",
        "  Generated by tools/foundation/generate_colors.py from the Android Material 3 roles",
        "  and the iOS brand palette in docs/brand/themes.json.",
        "-->",
        '<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="UnusedResources">',
    ]
    for theme in THEMES:
        lines.append(f"    <!-- {theme.capitalize()}: Foundation roles -->")
        for role, colour in values["colour"][theme].items():
            if role not in CARD_SHEET:
                lines.append(f'    <color name="foundation_{theme}_{snake(role)}">{colour}</color>')
        lines.append(f"    <!-- {theme.capitalize()}: Material 3 scheme -->")
        for role, colour in values["material"][theme].items():
            lines.append(f'    <color name="scheme_{theme}_{snake(role)}">{colour}</color>')
    lines.append("    <!-- Fixed roles: the same in every theme -->")
    for role, colour in values["materialFixed"].items():
        lines.append(f'    <color name="scheme_{snake(role)}">{colour}</color>')
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def main() -> int:
    values = json.loads(VALUES.read_text(encoding="utf-8"))
    brand = json.loads(BRAND.read_text(encoding="utf-8"))
    default = brand["default"]
    default_accents = brand["palettes"][default]
    palettes = {
        theme: with_brand_palette(values, palette, brand["tintOpacity"], None if theme == default else default_accents)
        for theme, palette in brand["palettes"].items()
    }
    failures = [f"{theme}: {failure}" for theme, palette in palettes.items() for failure in contrast_failures(palette)]
    if failures:
        print("Contrast below WCAG AA:", *failures, sep="\n  ")
        return 1
    failures = [f"{theme}: {failure}" for theme, palette in palettes.items() for failure in accent_failures(palette)]
    if failures:
        print("Theme accent checks failed (docs/redesign/ink-and-signal.md §4.5):", *failures, sep="\n  ")
        return 1
    default_palette = palettes[default]
    if values != default_palette:
        print(f"Update {VALUES.relative_to(ROOT)} to match the generated default palette.")
        return 1
    OUTPUT.write_text(resources(default_palette), encoding="utf-8", newline="\n")
    THEME_OUTPUT.write_text(theme_resources(palettes, default), encoding="utf-8", newline="\n")
    print(f"wrote {OUTPUT.relative_to(ROOT)} and {THEME_OUTPUT.relative_to(ROOT)}; every pair meets WCAG AA,"
          f" and every accent is {MIN_SIGNAL_DISTANCE} or more from each signal")
    return 0


if __name__ == "__main__":
    sys.exit(main())
