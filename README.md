# Trilingo

A small Android app for quick word translation between **English, German and Persian** — without opening a browser
and choosing "English to Persian" or "German to English" every time.

- **Type once, see both** — type a word in any of the three languages; its translation into the other two appears
  as you type. The language is detected automatically, or tap *English*, *German* or *Persian* to choose it. You can also choose in Settings which languages are shown as translations (e.g. only English).
- **German articles** — der / die / das in colour, with the plural, for every German noun.
- **Suggestions while typing** — dicti → dictionary; German words typed without ä/ö/ü/ß are understood (mude → müde).
- **All meanings** — not only one translation: the different meanings, grouped by word type (noun, verb…).
- **Examples** — real sentences with the word in all its forms (split verbs like *stehe … auf*, *give it up*, plurals),
  from [Tatoeba](https://tatoeba.org), translated into the other two languages.
- **Meaning first** — what a word means in its own language (like a monolingual dictionary), with a picture, examples, synonyms, opposites and word family; with Settings → Meaning first, the translation stays hidden until you want it.
- **Pronunciation practice** — a real recording of the word, record yourself and compare; **shadowing**: say a
  sentence after the voice and see which words were understood, with a score.
- **Word levels** — A1 … C2 next to English and German words.
- **Voice search** — say a word you heard but cannot spell.
- **Saved words and review** — star words into folders, review them with spaced repetition (FSRS) as flashcards,
  the other way round, by typing, by ear or in a sentence; export to Anki, and import word lists (CSV, tab-separated or Anki files).
- **Reader** — paste a text, open a web page or a book (EPUB, PDF, TXT): new words underlined, words being
  learned dotted, how much of it you know, a tap for the meaning.
- **Scan text** — photo or shared picture → tap any word to translate it (text recognition on the phone).
- **Check a sentence** and **grammar exercises** — practice questions, "find the mistake", five at a time with new sets on demand.
- **Conversations** — 63 everyday conversations at levels A1, A2 and B1 (doctor and dentist, pharmacy, offices, bank, flat, work, shops, café and restaurant, bus, train and taxi, hotel, post office, an emergency call, school and nursery, neighbours and friends…): listen to one, then play a role and say your lines, scored word by word.
- **Sound pairs** — pairs of words that differ in one sound that is easy to miss (u/ü, o/ö, ch/sch, th/s, w/v, ship/sheep…): hear one, pick which it was, then hear both; say them and see what the phone's recogniser heard.
- **Writing practice** — exam-style tasks in German and English (A2–B2): emails, formal letters, opinions and short notes, with useful phrases, a word counter, an optional timer, a check of mistakes, points and form, and a model text.
- **Grammar** — English and German grammar from A1 to C1 (269 lessons: 158 for German, 111 for English), explained in Persian, English or German, with tables and examples. **Cheat sheets**: each topic on one page (30 sheets: all the tables and the key rules), linked to the full lessons. Search by topic in any of the three languages or by a word (fernsehen → separable verbs); a looked-up word shows its grammar lessons too.
- **Conjugation** — for verbs, the conjugation in German, English and Persian, built in (works offline).
- **Widgets** — a search bar on the home screen that opens a small translate window right there, with buttons to speak a word, review saved words and scan text; make it taller to see the app's word of the day and your recent words. A second widget, *Word card*, reviews saved words on the home screen: tap the card to turn it over, then Again or Good.
- **The small window** — a word selected in any app ("Trilingo" in the text menu or Share), the bubble, the widget and the Quick Settings tile (*Translate*: copy a word, pull down, tap) open a small translate window over the app you are in, with the language to read it as, Save, and Listen.
- **From any app** — select a word and choose *Trilingo* in the text menu, share text to it, or use the Quick Settings tile.
- **Works offline** — optional offline translation of whole sentences (Google ML Kit, about 60 MB, downloaded only
  when you ask), a built-in dictionary of about 26,000 English and German words (and Persian through them), and every looked-up word is saved (can be turned off).
- **Quick-translate bubble** — an optional button over other apps: copy text, tap it, read the translation.
- **Learning** — saved words with folders, search and sort; review with spaced repetition; listen & write; words from a text at your level; grammar practice; backup and restore, also automatic into a folder you choose.
- **To do today** — a card on the first page with what comes next: words to review, today's lesson, the next Lektion of My class.
- **A1 exam practice** — four sets in the form of an A1 exam with our own texts: listening, reading, a form, a message, speaking; one part with explanations, or a whole set.
- **My class** — the study plan of a course book (*Starten wir! A1*, 12 Lektionen): each Lektion in parts (Overview, Notes, Words, Questions, Grammar, Writing), what to do before and after class, *Learn 8 new words* of the Lektion at a time (each introduced, then practised), a short quiz over its words, and three drills by themselves — meanings, der · die · das, plurals — over a Lektion or the whole book. Only the book is there: its words have a review of their own, apart from your saved words. A word of the book that you saved yourself comes in both.
- **Listen and copy** — speaker button when the phone's text-to-speech has the language; one-tap copy.
- **Two services** — Google Translate (default, with dictionary meanings) and MyMemory as backup; if one does not answer, the other is used.
- **Updates itself** from this repository's Releases (asks first; Android shows its own install confirmation).

## Data

German nouns from [German Wiktionary](https://de.wiktionary.org) via [german-nouns](https://github.com/gambolputty/german-nouns)
(CC BY-SA 4.0); grammar lessons in `app/src/main/assets/grammar` (written for this app, format in `Grammar.java`); word frequencies from [FrequencyWords](https://github.com/hermitdave/FrequencyWords) (lists CC BY-SA 4.0, code MIT);
example sentences from [Tatoeba](https://tatoeba.org) (CC BY 2.0 FR); meanings from [Wiktionary](https://www.wiktionary.org) (CC BY-SA)
and the [Free Dictionary API](https://dictionaryapi.dev); pictures from Wikimedia Commons / Wikipedia; drawings for actions and qualities from [ARASAAC](https://arasaac.org) (Sergio Palao, Government of Aragón, CC BY-NC-SA); photos and drawings from [Pixabay](https://pixabay.com) and [Unsplash](https://unsplash.com); word levels from
[Words-CEFR-Dataset](https://github.com/Maximax67/Words-CEFR-Dataset) (MIT, based on CEFR-J) and
[german-cefr-wordlist](https://github.com/ph98/german-cefr-wordlist) (MIT) — `tools/build_levels.py`;
fonts [Lexend](https://github.com/googlefonts/lexend) and [Sora](https://github.com/sora-xor/sora-font) (SIL Open Font License 1.1, texts in `app/src/main/assets/fonts`);
sentence checks by [LanguageTool](https://languagetool.org); text recognition by Google ML Kit; the offline dictionary from
Wiktionary translation tables (CC BY-SA) via [wiktextract / kaikki.org](https://kaikki.org) — `tools/build_dict.py`. `tools/build_data.py` rebuilds the word lists (`words_*.txt`) and the German nouns (`de_nouns.txt`) in `app/src/main/assets`.
The same list, with the licences, is in the app under *Settings → Sources and licences* (`Sources.java`).

## Privacy

No account, no analytics, no ads. Your saved words, history, course, reader texts and settings are kept on the
phone. Only single words of them are sent, to be looked up (see below: a saved word without a meaning, a word in
review, the word of the day). The app says the same in *Settings → Where your texts go*. Copies of your data exist only:

- in a backup file when you make one, or in the folder you choose for the automatic backup (a cloud folder, if
  you choose one, is synced by its own app);
- in Android's own backup to your Google account, if it is turned on on the phone: Android may then copy the
  app's data there and bring it back on a new phone. You turn this on or off in the phone's settings (Backup,
  under Google or System). The last letter in *Explain a letter* and the last text in *Words from a text* are left
  out of it, and out of the backup file: they stay on the phone until you clear them.

The answers and meanings of up to 5,000 looked-up words are kept on the phone as well, so they open without internet; they
are in no backup, and *Settings → Clear kept answers* deletes them.

What leaves the phone, and to whom:

- **Text you translate** — typed, shared or selected in another app, or copied and opened with the bubble —
  goes to Google Translate (`translate.googleapis.com`), or to MyMemory (`api.mymemory.translated.net`) when
  that service is chosen, or Google has not answered after a few seconds or asks for a break. So does what you say in voice search, the text read in a
  picture when you have it translated, and a word or sentence you tap in a text. The search does not wait for
  Enter: a short pause while typing is enough, and the first suggestion under the field (a word you have not typed
  to the end) is looked up ahead. The bubble reads the clipboard only when you open it, and never text the copying
  app marked as sensitive (e.g. a password).
- **A saved word that has no meaning yet**, for example from an imported word list: the app looks it up by itself at
  the same service, one word after another, when it starts and after an import.
- **The word you look up or review**, for meanings, pictures, recordings and examples: Wiktionary and Wikipedia (`*.wiktionary.org`,
  `*.wikipedia.org`, pictures from `commons.wikimedia.org`), the Free Dictionary API (`api.dictionaryapi.dev`),
  Tatoeba (`api.tatoeba.org`), ARASAAC (`api.arasaac.org`, `static.arasaac.org`), and Pixabay (`pixabay.com`)
  and Unsplash (`api.unsplash.com`) when the build has their keys. The pictures themselves are then downloaded
  from where these services keep them (`upload.wikimedia.org`, `pixabay.com`, `images.unsplash.com`), and the
  recordings from `upload.wikimedia.org` and `api.dictionaryapi.dev`.
- **The word of the day**, to the same sites, for a picture of it (looked for once a day); turn this off in Settings
  (Pictures on the day card and in Review).
- **A sentence or text you check** (only when you tap *Check*) in Check a sentence, in Writing practice, in the writing
  part of My class and in "Now you" at the end of a grammar lesson: LanguageTool (`api.languagetool.org`). A long text is
  sent in parts; drafts stay on the phone (and in your backup).
- **Words read aloud**: the phone's own text-to-speech service speaks them, usually Google's; it may use the internet
  for some voices. What you record under *My voice* stays on the phone.
- **A page you open in the reader**: the page's own site; the book or file you open stays on the phone.
- **Offline translation**, only when you download it in Settings: its language files come from Google (ML Kit);
  translating with it then happens on the phone. A text of more than three words translated this way is not sent later
  by itself, only when you tap *translate it online*.
- **Google ML Kit** (Scan text and offline translation): the text and pictures stay on the phone, but ML Kit
  may send Google usage and diagnostic data about itself (for example how long recognition took).
- **Speech**: voice search, shadowing, the conversations and "Say it" in Sound pairs use the phone's speech
  recogniser (usually Google's app). The app gets only the recognised text; the recogniser may send your voice
  to its provider, as that app's own settings and privacy terms say.
- **Updates**: the latest release is read from GitHub (`api.github.com`, `github.com`) and downloaded only when
  you agree (the download comes from `github.com` and GitHub's file hosts, `*.githubusercontent.com`).
- **A problem you report** (Settings → Report a problem): the browser opens GitHub with the version of the app and of
  Android filled in, nothing else; you write the rest and send it there yourself. Everyone can read it.

## Install

Download `Trilingo.apk` from the [latest release](https://github.com/samaliyan/Trilingo/releases/latest) and open it.
Android 8.0 or newer. `Trilingo-arm64.apk` is the same app, about a third smaller, for phones with a 64-bit processor
(nearly all since 2017); the app's own updates choose the right file.

## Build

Requires JDK 17, Gradle 8.7 or newer (the build server uses 8.9; there is no wrapper in the repository) and the
Android SDK (API 34). The only libraries are Google ML Kit text recognition (for *Scan text*) and ML Kit translation
(for translating without internet).

```
gradle assembleRelease
```

## Tests

| What | How |
| --- | --- |
| Core logic (JSON, both services' answers, language detection, history, fallback between services) | `bash tests/run_core.sh` (runs on every build) |
| Full app on Android 8.0 and 14 emulators with real internet: the main screens and flows (lookup, meaning page, saved words and review, practice drills, grammar, reader, scan of a shared picture, settings, backup and restore, import), the home-screen widget, offline mode, a crash check, and the in-app update from the published release (Android 14 only, with the signing secret). Not covered: the camera, the microphone, speech scoring and real speakers — see the device checklist. Screenshots go to the `ui-results-26` / `ui-results-34` branches | *Actions → UI test (emulator) → Run workflow*, or push to the `ui-test` branch |

Before each release, also go through the [device checklist](docs/DEVICE_CHECKLIST.md) on a real phone.

## Releases

Every push to `main` tests, lints and signs the APK, then publishes it as the GitHub release for the `versionName`
in `app/build.gradle`, with notes from `CHANGELOG.md`. The repository secret `SIGNING_PASSWORD` is required.
A push that changes only documentation (`*.md` files other than `CHANGELOG.md`, `docs/`), the UI test
(`tests/ui/`) or its workflow (`.github/workflows/ui-test.yml`) starts no build. A push whose changes since the
published version are only `CHANGELOG.md` (with those other files) updates that release's notes without a new
build, so phones are not offered an update that changes nothing.
