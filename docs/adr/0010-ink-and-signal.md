---
status: accepted
---

# The interface follows Ink & Signal

The December 2026 audit of 0.4.2 found two problems that a palette change alone could not fix. The accent sat beside Anki's own colours, so one green could mean Due, "done", selected or "press this". And the deck list spent its first third on a summary card, while the way to start studying sat above the Decks, out of thumb reach. [Ink & Signal](../redesign/ink-and-signal.md) answers both, on Android and iOS together.

This refines [ADR-0006](0006-direction-material-3-standard.md): Hayaki is still a Material 3 app with system type and tonal surfaces. It replaces the palette, the deck list's layout, the study bar and the finished screen described there, and the ten accents that [ADR-0007](0007-shared-hayaki-product.md) first shared.

## Considered Options

- **Keep the teal accent and adjust Due green.** Rejected: green is Anki's colour for Due, and users carry that meaning over from other Anki apps.
- **Keep the old accent as an eleventh Theme.** Rejected: both of its values sit within 0.08 (OKLab) of Due green, which is the collision this decision removes. Midnight stays the deep teal Theme.
- **Leave Add as the floating button and put Study in the top bar.** Rejected: studying is the daily action, so it belongs in thumb reach.

## Consequences

- Colour has three layers. Neutrals and signals are the same in every Theme. A Theme sets only its accent, the accent's soft container and a canvas tint. `generate_colors.py` and `ThemeAccentTest` fail if an accent comes within 0.12 (OKLab) of a signal, or if its text misses WCAG AA.
- Themes are quieter than in 0.4.2. Someone who chose Matcha or Amber for its bright colour sees a deep or a pale version of that hue.
- The floating button is Study. Add Note moves to the top bar, and the rest of the old add menu moves to the overflow.
- Nothing is drawn over the Card. Rating feedback, Undo and notices use the study bar.
- Settings is no longer a separate first level. Its pages are rows in More, in the same five groups as iOS.
- Stats keeps no streak.
- Large screens keep today's drawer and two-pane layouts. The specification's large-screen section waits until PRODUCT.md stops deferring that work.
