---
status: accepted
---

# In Dark and Black, Cards take the app's ground

Anki's default Card Templates say `.card { color: black; background-color: white }`, so a Card that obeys its template is a white block in a dark room. Anki itself, and Hayaki for iOS and Desktop, put `body.nightMode` above `.card` for that reason. Hayaki for Android did the opposite from 20 November 2026 (`fa6e5bf4c6`). Since 1 January 2027 Android follows the other two: in Dark and Black the Card has the Theme's study canvas and the app's text colour.

## Considered Options

- **Let the Card Template decide in every Appearance.** Rejected: it is the most faithful, but most templates are Anki's defaults or start from them, and none of those was written with a dark page in mind.
- **Change the default Card Templates.** Rejected: templates are part of the collection and sync to other apps.

## Consequences

- A template written for the dark keeps its say. Its night rules win whatever their order: `.nightMode`, `.night_mode` and `.ankidroid_dark_mode`, alone or with `.card`. In plain CSS, as in Anki and in Hayaki for iOS and Desktop, a bare `.nightMode` loses to `body.nightMode`. Android reads it as `body.nightMode`, because such templates already worked here.
- Hayaki for Desktop lays its canvas above the ground that `.card.nightMode` sets, and above the one that `.card` sets in Light, so only the text colour of such a rule shows there. On Android and iOS the whole rule applies.
- Colours that a template gives to parts of its content stay. Text without a colour of its own in a light box is therefore light on light, as on the other two.
- Black line art with a clear ground would vanish, so Android keeps light paper behind a picture that has more dark ink than light ink. The other two do not do this yet.
- Each app uses its own Card ground, so the shade of dark differs slightly between them.
- Light is unchanged.
