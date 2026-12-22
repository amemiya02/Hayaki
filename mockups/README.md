# Mockups

Disposable web Mockups for the Redesign, built with React, Tailwind and shadcn/ui.
They are pictures of screens to choose from, not app code. Only design values
(colour, type, spacing, shape) carry over to Android.

```bash
npm install
npm run dev
```

- `/` shows all three Directions.
- `/?d=paper`, `/?d=crisp` or `/?d=soft` shows one Direction.
- `/?compare=decks&lang=zh` shows one screen across the three Directions
  (`decks`, `question` or `answer`; `en` or `zh`).

- `/?d=paper&theme=dark` (or `black`) shows the chosen Direction in another theme.
- `/?themes=decks&lang=zh` shows one screen in Light, Dark and Black.
- `/?identity` shows the name and launcher icon candidates.
- `/?core=overview&lang=en` shows every Core Loop surface; `/?core=<surface>&lang=zh`
  shows one in Light, Dark and Black, and `/?decide=counts` (or `studybar`,
  `buttons`) shows a decision the owner makes. The surfaces are listed in
  `docs/redesign/core-loop/README.md`.
- `/?find=overview&lang=en` shows every finding-and-adding surface (card browser, note
  editor, previewer); `/?find=<surface>&lang=zh` shows one in Light, Dark and Black, and
  `/?find=decide-rows` (or `decide-search`, `decide-save`) shows a decision. The surfaces
  are listed in `docs/redesign/finding-and-adding/README.md`; their extra colour pairings
  (the proposed flag colours) are checked by `node scripts/check-find-contrast.mjs`.
- `/?rest=overview&lang=en` shows every surface of the rest of the app (Note Types,
  the Card Template editor, sync, first run, widgets, notifications);
  `/?rest=<surface>&lang=zh` shows one in Light, Dark and Black, and
  `/?rest=decide-note-types` (or `decide-sync`, `decide-welcome`) a decision. The
  surfaces are listed in `docs/redesign/the-rest/README.md`.
- `/?palette=compare&lang=zh` shows the candidate Light palettes, one per row, on the
  same five Light screens; `/?palette=<name>&lang=zh` (`current`, `plain`, `indigo`,
  `celadon`, `ink`) shows one. The candidates are in `src/mock/palette/palettes.json`
  and listed in `docs/redesign/light-palette/README.md`; check them with
  `node scripts/check-palette-contrast.mjs`.

The chosen Direction, Quiet paper, takes its colours from
`docs/redesign/quiet-paper.values.json`. Check every colour pairing in that
file against the Quality Bar with:

```bash
node scripts/check-contrast.mjs
```

Captured pictures are no longer kept on `main`. They are in
[`docs/redesign/` of version 0.6.0](https://github.com/amemiya02/Hayaki/tree/v0.6.0/docs/redesign).
