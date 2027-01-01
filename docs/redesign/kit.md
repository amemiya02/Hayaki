# The kit

Look here before you build a control for an Android screen. The kit holds the controls of the whole app, set up once with the Foundation's colours, sizes and motion, and with what a keyboard and a screen reader need. `ConventionsTest` fails when a screen sets up Material's own menu, sheet, text field, segments or slider beside it, except in the files it names.

The code is in [`common/android/src/main/java/com/ichi2/compose/ui`](../../common/android/src/main/java/com/ichi2/compose/ui). [`FoundationKitScreenshotTest`](../../AnkiDroid/src/test/java/com/ichi2/compose/ui/FoundationKitScreenshotTest.kt) draws the controls in their states, in English, Chinese and Japanese. The rules behind it are in [DESIGN.md](../../DESIGN.md).

## What to use for what

| You need | Use | Note |
| --- | --- | --- |
| The main action of a page | `PrimaryButton`, or `DockedAction` at the lower edge | one per screen |
| Another action beside it | `TonalButton` | |
| A quiet action | `TextAction` | |
| An action that cannot be undone | `DestructiveButton` | ask first, in a `ConfirmationDialog` |
| The commands of a screen | `HayakiMenu` | related ones in groups, delete last |
| The commands for one thing, such as a Deck | `ActionSheet` | the sheet's title is that thing's name |
| One choice or several | `ChoiceSheet` | applied at once |
| A Deck | `PickerSheet` | a search field, then the tree |
| Another sheet | `FoundationSheet` | from 600dp on it is a dialog by itself |
| A question, a message, a short list | `ConfirmationDialog`, `MessageDialog`, `SingleChoiceDialog`, `MultipleChoiceDialog` | inside `createPaperDialog` |
| One line of text | `TextInputDialog` | Done confirms |
| A text field | `HayakiTextField` | |
| A search field | `SearchField` | |
| Two to four choices that are always seen | `Segments` | a name that does not fit turns it into a field |
| A number in a range | `LabelledSlider`, or `HayakiSlider` if its name is already on the screen | |
| The name of a group of rows | `GroupHeading` | |
| The surface of a row in a group | `Modifier.segment` | |
| An empty or failed page | `PageHead` | |
| A place for what is still loading | `Loaded`, with `Placeholder` bars | shown after 150ms |
| A top bar over content that scrolls | `rememberScrolled` and `Modifier.barOverContent` | |
| The end of a list behind the navigation bar | `Modifier.scrollingPageEdges` and `pageBottomInset` | |
| Where the keyboard is | `Modifier.focusRing` | `Modifier.segment` has it |

## Values

`MaterialTheme.foundation` has the colours, type, spacing, shapes and motion. Choose by the job, never by the number.

- **Motion.** `foundation.motion.state()`, `quick()`, `expand()` and the others are a cut when animations are off, so nothing else has to ask.
- **Haptics.** `view.perform(Haptic.…)`. The steps of a slider and `DockedAction` have theirs. Rows, tabs, switches and menus have none.
- **Icons.** [`symbol.py`](../../tools/material-symbols/symbol.py) adds one. `_filled` is for the current tab and for play.

## Adding a part

Add one when a second screen needs it. Give it a test beside it and a place in `FoundationKitScreenshotTest`, and add a line to the table above.
