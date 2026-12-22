package io.github.samaliyan.trilingo;

/**
 * Where the app's words, sentences, pictures, services and fonts come from, with their licences (Settings → About →
 * "Sources and licences", {@link About}). Names and licences are proper names, so they are not in strings.xml. Every
 * address the app asks (Net, Services, Meaning, Examples, Pictograms, StockPhotos, SentenceCheck) has an entry here. Pure
 * Java.
 */
final class Sources {
    private Sources() { }

    /** One source: what the app has from it, its name, its licence, and its page (or "asset:" and a text in the app). */
    static final class Source {
        final String what, name, licence, link;

        Source(String what, String name, String licence, String link) {
            this.what = what;
            this.name = name;
            this.licence = licence;
            this.link = link;
        }
    }

    static final String ASSET = "asset:";

    static final Source[] ALL = {
            new Source("Meanings, word forms, the offline dictionary", "Wiktionary", "CC BY-SA 4.0", "https://www.wiktionary.org"),
            new Source("The offline dictionary, as extracted from Wiktionary", "wiktextract · kaikki.org", "CC BY-SA 4.0, GFDL", "https://kaikki.org"),
            new Source("German nouns with article and plural, from German Wiktionary", "german-nouns", "CC BY-SA 4.0",
                    "https://github.com/gambolputty/german-nouns"),
            new Source("English meanings and recordings, from Wiktionary", "Free Dictionary API", "CC BY-SA 3.0", "https://dictionaryapi.dev"),
            new Source("How often words are used, from film subtitles", "FrequencyWords", "Lists CC BY-SA 4.0, code MIT",
                    "https://github.com/hermitdave/FrequencyWords"),
            new Source("Levels of English words, based on CEFR-J", "Words-CEFR-Dataset", "MIT", "https://github.com/Maximax67/Words-CEFR-Dataset"),
            new Source("Levels of German words", "german-cefr-wordlist", "MIT", "https://github.com/ph98/german-cefr-wordlist"),
            new Source("Example sentences", "Tatoeba", "CC BY 2.0 FR", "https://tatoeba.org"),
            new Source("Pictures and recordings", "Wikimedia Commons", "Free licences, each file its own", "https://commons.wikimedia.org"),
            new Source("Pictures of things and places", "Wikipedia", "CC BY-SA 4.0, each picture its own", "https://www.wikipedia.org"),
            new Source("Drawings for actions and qualities, by Sergio Palao, owned by the Government of Aragón (Spain)", "ARASAAC", "CC BY-NC-SA 4.0",
                    "https://arasaac.org"),
            new Source("Photos and drawings", "Pixabay", "Pixabay Content License", "https://pixabay.com"),
            new Source("Photos", "Unsplash", "Unsplash License", "https://unsplash.com"),
            new Source("Translation", "Google Translate", "Google service", "https://translate.google.com"),
            new Source("Translation", "MyMemory", "Translated service", "https://mymemory.translated.net"),
            new Source("Sentence check", "LanguageTool", "Public service, software LGPL 2.1", "https://languagetool.org"),
            new Source("Text recognition and offline translation on the phone", "Google ML Kit", "ML Kit terms",
                    "https://developers.google.com/ml-kit/terms"),
            new Source("Font", "Lexend", "SIL Open Font License 1.1", ASSET + "fonts/Lexend-OFL.txt"),
            new Source("Font", "Sora", "SIL Open Font License 1.1", ASSET + "fonts/Sora-OFL.txt"),
    };
}
