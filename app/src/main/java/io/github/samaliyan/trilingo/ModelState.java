package io.github.samaliyan.trilingo;

/**
 * Whether the offline translation models may be on the phone, known without starting ML Kit (which sends
 * usage figures to Google): after one first check, users who never download them never start it at launch. Pure Java, so it is
 * tested without a phone; {@link OnDevice} keeps the remembered state.
 */
final class ModelState {
    private ModelState() {
    }

    /** The models remembered: not known yet (before this version), none, some (or a download started). */
    static final int UNKNOWN = -1, NONE = 0, SOME = 1;

    /**
     * Whether ML Kit must be asked which models are on the phone. Models come only from the download in
     * Settings, which first remembers {@link #SOME}: with {@link #NONE} remembered ML Kit is not started. Not
     * known yet (a first start, or the first start after an update from a version that did not remember it):
     * asked once, so models downloaded before are never missed; the answer is remembered from then on.
     */
    static boolean mustAsk(int stored) {
        return stored != NONE;
    }

    /** What is remembered after ML Kit answered: none or some models. */
    static int after(int modelsFound) {
        return modelsFound > 0 ? SOME : NONE;
    }
}
