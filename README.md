# Zelvi Keyboard

A **super lightweight, smooth Android keyboard** with no account, no ads
and no tracking. One universal APK runs everywhere from **Android 5
(API 21)** to the latest Android, on both **armeabi-v7a** and
**arm64-v8a** (pure Kotlin, zero native libraries, zero runtime
dependencies beyond the framework).

The typing surface closely follows the iOS 18 keyboard design language —
implemented from scratch in Kotlin with its own branding and assets
(not affiliated with Apple): light/dark themes, system-style key
shadows, the magnification popup bubble, long-press accent strip,
slide-on-spacebar cursor movement, swipe typing with a glowing trail,
and crisp short-tick haptics. The emoji picker additionally **bundles
emoji images and a colour emoji font**, so the newest emojis are visible
in the picker even on Android 8, whose system font long predates them.

## Highlights

- **Lightweight by design** — framework-only Kotlin, custom Canvas
  keyboard (no per-key views, no layout inflation while typing),
  preallocated paints/paths, R8 minification + resource shrinking.
- **iOS 18-style experience**
  - Light & dark themes (system / light / dark in settings)
  - Lowercase key labels that uppercase with shift/caps, like iOS
  - Springy key popup bubble over the pressed key
  - Long-press a letter for accents (à á â ä…), long-press `.` for `, ? ! …`
  - One-shot shift, double-tap shift for caps lock, delete auto-repeat
  - Slide on the spacebar to move the cursor
  - Swipe typing (QuickPath style) decoded on-device
  - Suggestion bar with expand chevron, autocorrect on space
  - Haptics on every key, stronger tick for enter/caps lock
- **Latest emojis on old Android** — Unicode 15.1 and selected 16.0
  emojis included. The picker renders bundled Twemoji PNGs / Noto
  Color Emoji font; inserted text is standard Unicode, so modern
  receivers (WhatsApp, Telegram, browsers…) render it natively.
- **Field-aware** — no suggestions or autocorrect in password fields,
  action-key labels (`search`, `go`, `done`, `next`) follow the editor,
  numeric fields open the numbers page.
- **Voice typing** mic key using the system speech recognizer.

Suggested emojis/search words are English-tuned; other languages use
their own layouts and dictionaries (see below).

## Languages

Languages are **data packs**, not code paths: a pack is letter rows +
an optional word list (`assets/dict/<id>.txt`, most frequent first) +
a subtype entry in `res/xml/method.xml`. Only the active pack loads
into memory, so supporting many languages does not make the app heavy.

| Pack | Layout | Dictionary | Notes |
| --- | --- | --- | --- |
| English (US) | QWERTY | Top-10k words (74 KB), suggestions + autocorrect + swipe | Full |
| اردو (Urdu) | Urdu rows, logical RTL | Bundled starter word list | Suggestions; swipe stays Latin-only |
| Français | AZERTY | — (add `dict/fr.txt`) | Accents via long-press |
| Deutsch | QWERTZ | — (add `dict/de.txt`) | Accents via long-press |
| Español | QWERTY + ñ | — (add `dict/es.txt`) | Accents via long-press |

To add a language: add a `LanguagePack` in
`engine/Languages.kt`, drop its word list in `assets/dict/`, and add a
subtype to `res/xml/method.xml`. For downloadable packs later, the same
pack format can be fetched on demand instead of shipping every
dictionary inside the APK.

## Emojis on Android 8 — how it works

System emoji fonts are part of the OS: Android 8 ships an old set, which
is why new emojis show as boxes there. Zelvi sidesteps that inside its
own picker:

1. `tools/fetch_emoji_assets.py` downloads Twemoji 72×72 PNGs
   (CC-BY 4.0, licence copied next to them) and the Noto Color Emoji
   font (OFL-1.1) into `assets/emoji/` and `assets/fonts/`.
2. The picker draws PNG → bundled font → system font, in that order.
3. Tapping inserts standard Unicode text via `InputConnection`, so the
   receiving app (most modern chat apps ship their own emoji renderer)
   displays it correctly.

Honest limitation: a *receiver* app with a pre-2015 emoji font and no
own renderer may still box the very newest codepoints. Nothing a
keyboard can do about the receiving app's font — but the picker itself
always shows the real emoji.

## Build locally

You need JDK 17 and the Android SDK (API 35). Then:

```bash
python3 tools/fetch_emoji_assets.py   # optional but recommended (emojis)
./gradlew testDebugUnitTest           # JVM unit tests (dictionary, emoji data)
./gradlew assembleRelease             # universal release APK
# -> app/build/outputs/apk/release/app-release.apk
```

No native code is built, so the single APK is universal:
`armeabi-v7a`, `arm64-v8a` and x86 all use the same file.

### Enable it on a phone

1. Install the APK and open **Zelvi Keyboard**.
2. Tap **Enable in system settings** and turn Zelvi Keyboard on.
3. Tap **Choose as current keyboard** (or tap a text field and pick it).

## CI & releases (GitHub Actions)

- **Build workflow** (`.github/workflows/build.yml`): on every push/PR
  it fetches emoji assets, runs tests + lint and builds debug/release
  APKs as workflow artefacts.
- **Release workflow** (`.github/workflows/release.yml`):
  - Trigger it by pushing a tag such as `v1.0.0`, **or** run it manually
    (`workflow_dispatch`) with a version like `v1.0.0`.
  - It builds the universal release APK.
  - It **renames** it to `zelvi-keyboard-<version>-universal.apk`
    (plus a `.sha256` checksum file).
  - For manual runs it then **creates the new tag** and pushes it.
  - Finally it **creates/updates the GitHub Release for that tag** and
    attaches the renamed APK under the release.

Optional signing secrets (otherwise CI falls back to debug signing so
artefacts stay installable — do not ship debug-signed builds to users
you don't control):

| Secret | Purpose |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` keystore |
| `RELEASE_STORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias |
| `RELEASE_KEY_PASSWORD` | Key password |

## Project structure

```
app/src/main/java/com/zelvior/keyboard/
  ZelviImeService.kt        IME glue: editor connection, autocorrect,
                            suggestions, cursor, languages, voice
  KeyboardSettings.kt       SharedPreferences-backed settings
  Haptics.kt                Crisp tick/strong haptics, API 21+
  engine/
    Languages.kt            Language packs, layouts, accent tables
    Dictionary.kt           Suggestions, autocorrect, swipe decoding
  data/
    EmojiData.kt            Emoji catalogue, skin tones, graphemes
  ui/
    KeyboardView.kt         Canvas keyboard: keys, bubble, accents,
                            swipe trail, suggestion bar
    EmojiPickerView.kt      Scrollable emoji grid (images/font/system)
    EmojiKeyboardView.kt    Emoji page: search entry, tabs, delete
  EmojiSearchActivity.kt    Dedicated emoji-search screen
  MainActivity.kt           Setup + settings screen
app/src/main/assets/
  dict/en.txt, dict/ur.txt  On-device dictionaries
.github/workflows/          build.yml, release.yml
tools/fetch_emoji_assets.py Emoji asset bundler (also run by CI)
```

## Third-party assets

- English word list: `first20hours/google-10000-english` (MIT —
  see `assets/dict/WORDLIST-LICENSE.md`).
- Emoji images (generated at build time): Twemoji, CC-BY 4.0.
- Emoji font (generated at build time): Noto Color Emoji, OFL-1.1.

## Roadmap

- Frequency dictionaries for FR/DE/ES and a larger Urdu list
- Downloadable language packs so the base APK stays tiny
- Subsetted emoji font (smaller than shipping every Twemoji PNG)
- Two-thumb multitouch and improved swipe scoring with touch geometry
- Clipboard history and one-handed mode

Zelvi Keyboard is an independent project, built from scratch. Apple,
iOS and iPhone are trademarks of Apple Inc.; this project is not
affiliated with or endorsed by Apple.
