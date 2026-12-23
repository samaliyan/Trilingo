package io.github.samaliyan.trilingo;

import java.util.ArrayList;
import java.util.List;

/** One sound at a time: who starts stops the others; what a tap on a speaker does. */
public final class SoundTurnsTest {
    private static int checks, failures;

    private static void ok(boolean b, String what) {
        checks++;
        if (!b) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) {
        SoundTurns t = new SoundTurns();
        List<String> stopped = new ArrayList<>();
        // each tells that it ended when it is stopped, as the player and the phone's voice do
        Runnable voice = () -> {
            stopped.add("voice");
            t.end("voice");
        };
        Runnable player = () -> {
            stopped.add("player");
            t.end("player");
        };
        t.start("voice", voice);
        ok(stopped.isEmpty(), "nobody to stop");
        t.start("player", player);
        ok(stopped.toString().equals("[voice]"), "a recording stops the phone's voice: " + stopped);
        t.start("voice", voice);
        ok(stopped.toString().equals("[voice, player]"), "the voice stops the recording: " + stopped);
        t.start("voice", voice);
        ok(stopped.size() == 2, "the next text of the same voice stops nobody: " + stopped);
        ok(!t.end("player"), "one that is not its turn ends nothing");
        ok(t.end("voice"), "the last one ends");
        ok(!t.end("voice"), "ended once only");

        // a recording asked for, still on its way: known by the count whether another sound started since
        int turn = t.count();
        ok(turn == t.count(), "nothing started");
        t.start("voice", voice);
        ok(turn != t.count(), "a newer sound started");
        t.end("voice");
        ok(turn != t.count(), "also when it has ended by then");

        stopped.clear();
        t.start("player", player);
        t.stopAll();
        ok(stopped.toString().equals("[player]"), "a call stops what is played");

        long again = 4_000;
        ok(SoundTurns.tap(false, 5, -1, again) == SoundTurns.SAY, "first tap");
        ok(SoundTurns.tap(true, 5, 900, again) == SoundTurns.SLOW, "a word tapped again: slowly, also while it is said");
        ok(SoundTurns.tap(false, 5, 5_000, again) == SoundTurns.SAY, "much later: as the first");
        ok(SoundTurns.tap(true, 200, 900, again) == SoundTurns.STOP, "a long text tapped again: stopped");
        ok(SoundTurns.tap(true, 200, 30_000, again) == SoundTurns.STOP, "stopped later too");
        ok(SoundTurns.tap(false, 200, 30_000, again) == SoundTurns.SAY, "over: said again");
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) System.exit(1);
    }
}
