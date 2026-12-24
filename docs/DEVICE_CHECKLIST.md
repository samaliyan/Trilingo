# Device checklist before a release

Work through this list on a real phone before each release. The emulator UI test covers a lot, but it does not
cover the camera, the speaker, the microphone, a real home screen or an upgrade from the version people have now.
Try it on one recent phone (Android 13 or newer) and, when you can, on one old or slow phone (Android 8–10).
Tick what you tried, and write down what failed together with the phone and the Android version.

Before you start, make a backup on the phone with the **previous** release: Settings → Backup → Back up now.

## Install and upgrade

- [ ] Install the new APK **over** the previous release, without uninstalling first. Saved words, folders, review
      times, history, the learning plan, reader texts, writing drafts and settings are all still there.
- [ ] The version in Settings → About is the new `versionName`.
- [ ] In-app update: on a phone with the previous release, "Check for updates now" finds the new release.
      Android shows its own install confirmation, and the data is kept after the update.
- [ ] Fresh install (uninstall first, or use a second phone): the introduction (onboarding) asks for language, level and
      explanations first; closed there (Back, or swiped away) it asks again at the next start, answered it shows once.
      On a small phone or with the largest text "More below" says that there is more, and Next shows it first.
      "Show the introduction" in Settings shows it again.
- [ ] First start without internet: the app opens and the built-in dictionary works. Nothing hangs on "Loading…".

## Translation and lookup

- [ ] Type a German, an English and a Persian word. The language is found by itself, and the other two
      translations appear as you type. Tapping a language chip forces that language.
- [ ] Typing suggestions: "mude" finds müde, "dicti" offers dictionary, a typo asks "Did you mean …?".
- [ ] German nouns show der/die/das in colour with the plural.
- [ ] Airplane mode: a common word still translates (offline dictionary). An unknown word or a sentence gives a
      clear message, not an endless spinner.
- [ ] On mobile data with "Download on Wi-Fi only" on: the row says "Waiting for Wi-Fi…"; "Use mobile data" starts the
      download, "Stop" ends it (the row offers the download again). On Wi-Fi it begins by itself, also with a VPN on. In airplane
      mode the row says "No internet"; Wi-Fi switched off during the download, that it goes on with Wi-Fi.
- [ ] Offline translation (Settings → Translate without internet): download it (respect "Download on Wi-Fi only"), then
      translate a sentence in airplane mode. Delete it again.
- [ ] Translation service: switch to MyMemory and back to Google, and translate a word after each switch.
- [ ] Look up a Persian word (خانه) and tap its star: "Saved: das Haus". It is under German in Saved words; a second tap
      on the star takes it out again. Star and share a translated sentence.
- [ ] Star بانک, then look up نیمکت: its star is off, and a tap says "Meaning added to: die Bank". The one card has both
      meanings, its folder and its reviews. A tap on the star of نیمکت now asks "Remove die Bank?": this meaning, the whole
      word, or Cancel; each with Undo. The same in Recent (swipe) and in the bubble, where a second tap brings it back.
- [ ] Write a line of your own on a saved word's card, then tap its star: it asks before the word goes. A card with nothing
      but the meaning looked up goes at once, as before.
- [ ] Star fragen, then look up Fragen (with its capital): its star is off, and starring it makes a second card.
- [ ] Choose another meaning under "Which meaning?" for a saved word, also in airplane mode: the saved card has it too,
      and Review keeps the card's place. A meaning you wrote yourself stays. The card has no word of the other meanings.
- [ ] Look up Schloss online and choose قفل: beside lock stand no chateau, manor or castle, on the page and in the small
      window; "Other words" on the page shows them.
- [ ] Look up Geschäfte: "Which meaning?" has مغازه‌ها and the word for deals; tap each, also in airplane mode. Banken and
      Bänke have no choice. springs (English) has بهارها, چشمه‌ها and فنرها; "matches" as a verb (he matches) has none.
- [ ] Recent: scroll far down, open a word, go Back: the list is where it was. Search in it; "Show more" goes on past
      100 words.
- [ ] Write a sentence in the text field: the keyboard offers words from the second word on, also a floating keyboard
      or one plugged in.
- [ ] From another app: select text → Trilingo in the text menu; share text to Trilingo; the Quick Settings
      tile opens it.
- [ ] Quick-translate bubble: turn it on (the overlay permission is asked), copy text in another app, tap the
      bubble and see the translation. Drag the bubble to × to turn it off.
      Turn the phone: the bubble stays at its side. Open Trilingo: the bubble is gone until you leave the app.
- [ ] Select a word in a text you are writing (a message, a note) → Trilingo → Replace: the translation takes its place.
- [ ] Voice search: say a word. The phone's own recogniser opens (Trilingo asks for no permission here) and the
      word it heard is looked up.
- [ ] Record on the meaning page: the microphone permission is asked once; after "Don't ask again", Record says
      so and opens the app's settings.

## Meaning page

- [ ] Open a noun, a verb and an adjective: the meaning in its own language, examples, synonyms, opposites and
      word family are shown. The translation can stay hidden until you tap it.
- [ ] A picture is shown for a concrete noun, with its credit (author, licence, source) under it. A tap on the picture
      enlarges it; there a tap on the credit opens the picture's own page.
- [ ] On a slow connection, scroll down before the picture comes: the text you read does not move.
- [ ] Settings → Display → "Pictures of looked-up words" off: only the app's own drawings are shown.
- [ ] Small words: an adverb such as "manchmal", "immer" or "heute" shows an ARASAAC drawing of what it means
      (for "manchmal", boxes with only some ticked), never a photo. A preposition gets no picture, and there is
      never a picture of another word. ARASAAC drawings also show for actions and qualities.
- [ ] Verb conjugation (German, English, Persian) opens and works offline.
- [ ] The speaker reads the word. With no text-to-speech voice for the language, it is dimmed and a tap explains how
      to install one.
- [ ] Play a long text, then a word, a pronunciation from the internet or your own recording: only one is heard at a
      time, and a second tap stops it. Recording stops the voice first.
- [ ] Turn the phone, or switch dark mode, with "Word family" or the verb table open: the page stays at its place and
      the panel is still open.

## Word of the day (home page)

- [ ] The card shows today's word large, its kind, a German noun's article and plural (nouns only), and its
      meaning in the other two languages.
- [ ] With a picture: the picture and its credit show, and the photo's edge does not show in the dark theme.
- [ ] A pictogram (ARASAAC drawing) word: the drawing shows instead of a photo.
- [ ] Without a picture (airplane mode, or "Pictures on the day card and in Review" off in Settings): the card has no
      empty frame and no picture of another word. It shows an example sentence with the word in bold and the
      sentence's meaning below (also in airplane mode).
- [ ] The speaker sits right after the word, with or without a picture, and stays there when the picture
      loads. A long word wraps to the next line with the speaker beside it.
- [ ] Star the word: it is saved, and the card keeps the same word for the rest of the day, also after
      restarting the app.

## Saved words and review

- [ ] Star and unstar words on the home page, in the meaning page, in Phrases, in Stories and in the scanner.
      The star changes at once everywhere.
- [ ] Saved words: create, rename, merge (rename to an existing name) and delete a folder. Words of a deleted
      folder stay saved.
- [ ] Search in Saved words ("mude" finds müde), each sort order, the Hard words filter, and "Show more" on a list
      longer than 300 words.
- [ ] Review: Again / Good / Easy show their next times. "Again" brings the word back in the session. The
      scope row (All, German, English, each folder) shows the right counts.
- [ ] The other review modes (the other way round, by typing, by ear, in a sentence).
- [ ] Progress: streak, week goal, the "next 7 days" forecast and the charts.
- [ ] With a big notebook (import a list of a few thousand words): Saved words, typing in its search box,
      Review and Progress open without a visible stall.

## Practice

- [ ] Practice hub: each drill opens (type the word, der/die/das, plurals, verb forms, sentence drills,
      listen and write, letters, placement test).
- [ ] Conversations: the list shows all 63 under the headings A1, A2 and B1, your level first (with the German and with the English chip), and a
      few from each level open.
- [ ] Conversations: listen to one, then play a role. The other person's lines are spoken, your words are scored,
      and "Hide my lines" and "I said it" (phone without speech recognition) work. The best score is kept.
      After a line that was heard wrongly, "I said it right" lets it count as said. Back during a role asks first.
- [ ] Stories: read one, tap a word for its meaning, save a word from it. Back in the list, it stands where it was left.
- [ ] Stories: open one from far down the list and go back at once: it is not marked as read, nor after turning the phone.
      Scroll another one to its end: it is. A conversation scrolled to its end gets its ✓ too.
- [ ] Earphones: start a story (or any text) reading aloud, screen on or off, and pull the plug or switch the Bluetooth
      earphones off: the voice stops and does not go on through the loudspeaker.
- [ ] Stories and conversations: start reading aloud (or a role) and switch the screen off with the power button. The
      voice goes on to the end of the part; unlocked with another app in front, it stops at the next sentence. Try a
      phone that saves power strictly too (Samsung, Xiaomi).
- [ ] Sound pairs: hear a word and pick it, hear both, and "Say it" with the recogniser. Without a voice the screen
      stays closed and explains why.
- [ ] Shadowing: say a sentence after the voice. Numbers, times and "z. B." are scored fairly.
- [ ] Writing practice: write a draft, rotate the phone, close the app, and come back. The draft is still there.
      Check marks mistakes, and the model text opens after the check.
- [ ] Grammar: open a lesson, a cheat sheet and an exercise, and search by topic and by a word.
- [ ] Check a sentence (needs internet): mistakes are marked with explanations. Without internet you get a
      clear message.

## Reader and scan

- [ ] Reader: paste a text, open a web page, and open an EPUB, a PDF and a TXT file. New and learning words are
      coloured, and a tap shows the meaning.
- [ ] Scan text with the camera: the permission is asked, text is recognised (ML Kit) and a tap on a word
      translates it. Also try a shared picture from the gallery.
- [ ] Scan in airplane mode: recognition still works on the phone.
- [ ] Scan: hold a finger on a line and draw over others (also down past the edge: the page moves on); a finger that
      moves at once only scrolls. With TalkBack each word is read out and a double tap translates it.
- [ ] Scan: a scrolling screenshot (many screens long) is read in parts, its first words can be tapped meanwhile.
- [ ] Scan: correct a word in the text, switch the phone's dark mode: the correction is still there. Back asks before
      it is lost; with the answer open, Back closes the answer first.
- [ ] Scan: a photo held a little askew: a finger held on a line chooses that line only, also near the lower edge.
- [ ] Scan: share two or three pictures at once from the gallery: "Picture 1 of 3", Next and Previous.
- [ ] Words from a text at your level: they are found, and "save all" adds them to a folder.

## Backup and restore

- [ ] Back up now: the file `trilingo-backup-YYYY-MM-DD.json` is saved where you chose.
- [ ] Restore that file on a fresh install: words, folders, review times, history, course, grammar, reader,
      writing drafts, best scores and settings come back. Restoring again adds nothing twice.
- [ ] Restore the backup made with the previous release (see the top of this list).
- [ ] A file that is not a backup (any other JSON or a picture) is refused with a message.
- [ ] Automatic backup twice on one day (change something, leave the app, wait, again): one file of today is left, with
  a higher number in its name, and Restore offers it. In a cloud folder there may be two of today for a while.
- [ ] Automatic backup: choose a folder (also a cloud folder), set Daily, and check the next day that
      `trilingo-auto-YYYY-MM-DD.json` is there. Only the newest 4 are kept, and other files in the folder are left alone.
- [ ] Export for Anki and import that file again: the language, folder and meaning come back. Import a CSV made
      in a spreadsheet; a non-UTF-8 file or a file over 2 MB is refused with a clear message.
- [ ] Print / save as PDF of the saved words.

## Reminders, widgets and notifications

- [ ] Daily reminder (Learn): set a time a few minutes ahead. On Android 13+ the notification permission is asked.
      The notification comes, and a tap opens the app.
- [ ] Restart the phone: the reminder still comes (boot receiver). It comes within about ten minutes of its time,
      also with the phone lying still in the evening, and only once a day.
- [ ] Leave a level test, a lesson and a review half done, press Home, then tap each button of the search widget, the
      Word card's word and the reminder: the page asked for comes, and Back leads to the test, lesson or review as it
      was. The same after the phone has closed the app in the background (Developer options, background process limit).
- [ ] Search widget: add it from Settings, try a small and a tall widget, the small translate window, and the
      speak, review and scan buttons.
- [ ] Word card widget: it shows a due word. Show turns it over, and Again or Got it answers it and brings the
      next one. With nothing due, Next word goes on. Widget colours follow the setting.

## Display and accessibility

- [ ] Dark theme, light theme and "Phone setting". Check the home page, the meaning page, review and the widgets.
- [ ] Text size Extra large in Settings, **and** the phone's largest font and display size. No text is cut,
      buttons are reachable, and the word-of-the-day card wraps cleanly.
- [ ] Rotate the phone on the home page, the meaning page, review, writing practice and the reader. Nothing is
      lost, and nothing is looked up twice.
- [ ] Persian text is right-to-left and mixed lines read correctly.
- [ ] TalkBack: the home page, the star, the speaker and the review buttons are read with useful names, and you
      can review a card with TalkBack on.
- [ ] Vibration on right and wrong answers, and the setting that turns it off.

## Hard conditions

- [ ] Airplane mode throughout one session: no crash, and each screen that needs the internet says so.
- [ ] A slow or unstable connection (switch Wi-Fi off in the middle of a lookup): the other service or the
      offline dictionary is used, and there is no endless spinner.
- [ ] Low storage (fill the phone until under ~100 MB is free): saving a word shows "could not save" once
      instead of losing changes silently. The offline download says there is not enough space.
- [ ] Kill the app from Recent apps right after saving a word, then reopen it: the word is still saved.
- [ ] Clear history: the question says what goes, and saved words stay.
- [ ] Battery saver on: the reminder and the automatic backup still happen.
