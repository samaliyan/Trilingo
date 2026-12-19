package io.github.samaliyan.trilingo;

/**
 * Tells whether a permission the user just refused is refused for good, i.e. Android will not show the
 * question again and the only way left is the app's page in the phone's settings. Android's own hint
 * ("should show rationale") is false both then and before the very first question, and a question the user
 * only dismissed (Android 11+) also leaves it false — so it is combined with whether the app had already
 * been refused this permission before. Pure Java (no Android), so the cases can be tested.
 */
final class PermissionAsk {
    private PermissionAsk() {
    }

    /**
     * {@code refusedBefore}: this permission had already been refused on this phone before this answer;
     * {@code willAskAgain}: Android's "should show rationale", read right after this refusal.
     */
    static boolean blocked(boolean refusedBefore, boolean willAskAgain) {
        // a first refusal is never "for good": on Android 8–10 the "don't ask again" box only appears from the
        // second question, and from 11 on the first refusal still lets the app ask once more; a false hint
        // after a first answer means the question was only dismissed
        return refusedBefore && !willAskAgain;
    }

    /**
     * Whether to remember, after this refusal, that the permission was refused. Only a refusal after which
     * Android would still ask counts: a question only dismissed (Back, a tap outside; Android 11+) also leaves
     * the hint false, and counting it would make a second dismissal look like "refused for good".
     */
    static boolean remember(boolean refusedBefore, boolean willAskAgain) {
        return refusedBefore || willAskAgain;
    }
}
