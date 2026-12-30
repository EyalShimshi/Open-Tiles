# Translating Open Tiles

Open Tiles is in English and Hebrew. You can help bring it to your language.

Open Tiles is translated on **[Hosted Weblate](https://hosted.weblate.org/hosting/)**, a website for
translating free software (free for libre projects). You translate in your browser, one sentence at
a time; Weblate sends your work to the project as a pull request, and the next build has it. The
project's Weblate page will be linked here and in the [README](README.md) once it is set up (see
[For the maintainer](#for-the-maintainer)).

You can also translate without Weblate: edit the files below and open a pull request on GitHub.

## How to translate

1. Open the Open Tiles project on Hosted Weblate and sign in (with GitHub, or an e-mail address).
2. Choose your language, or start a new one.
3. Translate. Weblate shows the English next to your words, and warns when a placeholder is missing.
4. To see your words in the app, install the next build after your translation is merged
   ([releases](https://github.com/EyalShimshi/Open-Tiles/releases)) and set your phone, or Open
   Tiles alone (Android 13 and newer: *Settings → Apps → Open Tiles → Language*), to your language.

## Where the words are

English is the source, in `app/src/main/res/values/`:

| File | What it holds |
|---|---|
| `strings.xml` | Most of the app: the game, results, Settings, Tap Studio, Tile Lab, the calibration, the music scanner |
| `strings_play.xml` | The game's extras: X-ray, the line that follows your taps, slides, making tiles, the slide looks |
| `strings_design.xml` | The design gallery and the 30 designs |
| `strings_updates.xml` | The app's own update check |
| `strings_library.xml` | Albums, the song panel, the short Settings and Advanced mode |
| `strings_modifiers.xml` | Modifiers, the health bar, scores and ranks |

Translations sit next to them in `app/src/main/res/values-<language>/`, with the same file names.
Hebrew is `values-iw` (Android's old code for Hebrew).

## Rules

- **Keep the placeholders** exactly: `%1$s` (a word or a name), `%1$d` (a whole number), `%1$.1f`
  (a number with one decimal), `%%` (a percent sign). You may move them in the sentence; keep the
  number in each (`%2$s` stays `%2$s`).
- **Plurals:** some strings have a form for each number your language tells apart (in English *one*
  and *other*; in Hebrew *one*, *two* and *other*). Weblate shows the forms your language needs.
- **Right-to-left languages:** wrap a value that may be in another script (a song's or an album's
  name, a number) in the isolates `\u2068` and `\u2069`, so it doesn't jumble the sentence. The
  Hebrew does this: `מ-\u2068%2$s\u2069`.
- **Don't translate "Open Tiles"**, the app's name. Everything else may be translated, the names of
  features (Tap Studio, Tile Lab, X-ray) and modifiers (Ghost, Zen) too, as the Hebrew does. Rank
  letters (SSS to E) aren't in the files: they stay letters.
- **Short, plain words.** Buttons are small, and the app shows them in capitals in languages that
  have them: write them in normal case. Use the same word for the same thing everywhere (the
  modifiers are *שינויי משחק* in Hebrew, every time). No marketing.
- **Apostrophes** are written `\'` in the files (Weblate does this for you).

## For the maintainer

How to create the Weblate project, once (GitHub #12). Weblate changes its menus now and then: where a
name below doesn't match, look for the same setting nearby, and see
[Weblate's documentation](https://docs.weblate.org/).

### 1. The project

1. Sign in to [hosted.weblate.org](https://hosted.weblate.org/) with GitHub, as the owner of the
   repository.
2. Add a new translation project (*Add new translation project*, or the hosting page,
   [hosted.weblate.org/hosting](https://hosted.weblate.org/hosting/)) and ask for the free libre
   hosting:
   - project name: **Open Tiles**;
   - project website: **https://github.com/EyalShimshi/Open-Tiles**;
   - license: **GPL-3.0-or-later**.

   Weblate approves libre hosting by hand; its hosting page says what it needs.

### 2. Connect GitHub (recommended)

In Weblate, *Connect GitHub account* and install the [Hosted Weblate app](https://github.com/apps/hosted-weblate)
on the account that owns the repository, with access to **Open-Tiles** only. With the app, Weblate
clones the repository, pushes its translations to a branch and opens pull requests, and hears about
new commits by itself: no webhook, deploy key or collaborator is needed. Then import the components
below from the connected account.

### 3. A component for each strings file

Make one component for each of the six files (`strings`, `strings_play`, `strings_design`,
`strings_updates`, `strings_library`, `strings_modifiers`), with these settings; `<file>` is the
file's name without `.xml`:

| Setting | Value |
|---|---|
| Component name | The file's name, for example `strings_library` |
| Version control system | Git (or the GitHub pull-request option; the app's import chooses for you) |
| Source code repository | `https://github.com/EyalShimshi/Open-Tiles.git` |
| Repository branch | `main` |
| File format | Android String Resource |
| File mask | `app/src/main/res/values-*/<file>.xml` |
| Monolingual base language file | `app/src/main/res/values/<file>.xml` |
| Template for new translations | Leave it empty (see below) |
| Language filter | The default |
| Source language | English |
| Edit base file | Off: English changes come from the code |

- **Template for new translations:** Weblate's own advice for Android files is to leave it empty: a
  new language then starts from an empty file, and Android shows English for whatever isn't
  translated yet. The same base file also works, but then every string is present in the new
  language from the start, before anyone has translated it.
- **One clone for all six:** for the second to sixth components, the repository can be
  `weblate://open-tiles/strings` (the project's and the first component's short names in Weblate),
  so they share the first component's clone and its push settings.
- **Language code style:** set it to *Android style* in the component's settings, so new languages
  get Android's folder names (for example `values-pt-rBR`).

### 4. Pushing translations back as pull requests

With the GitHub app (step 2) this is already done: Weblate commits the translations, pushes a branch
and opens (or updates) one pull request. Keep *Push on commit* on.

Without the app, in the component's settings:

- choose the GitHub pull-request option for *Version control system*, and leave *Push branch*
  empty: Weblate forks the repository and opens pull requests from its fork; or
- give Weblate a way to push: add Weblate's SSH key (shown in Weblate, in the project's or the
  component's repository settings) on GitHub as a deploy key with write access (*Settings → Deploy
  keys*), or add Weblate's push user (`weblate`, `hosted@weblate.org`) as a collaborator; then set
  the *Repository push URL* to `git@github.com:EyalShimshi/Open-Tiles.git` and a *Push branch*
  such as `weblate`, and open the pull request from that branch.

Then add Weblate's webhook to the repository, so Weblate pulls new strings after each push: on
GitHub, *Settings → Webhooks → Add webhook*:

- Payload URL: `https://hosted.weblate.org/hooks/github/`
- Content type: `application/json`
- Which events: *Just the push event*

### 5. Hebrew is `iw`

Android keeps Hebrew in `values-iw`, an old code; Weblate's own code for Hebrew is `he`. Check that
each component lists **Hebrew** with its strings already translated, not a new, empty language. If
it doesn't, add the alias `iw:he` in the project's *Language aliases* setting. A new language also
goes into `app/src/main/res/xml/locales_config.xml` (with its modern code: Hebrew is `he` there), so
Android 13 and newer offer it as the app's language.

### 6. Link it

Once the project works, link its Weblate page from the README (*Contributing*) and from the top of
this file. Weblate also offers a translation status badge for the README.

Day-to-day work with Weblate's pull requests: [MAINTAINING.md](MAINTAINING.md#translations-weblate).
