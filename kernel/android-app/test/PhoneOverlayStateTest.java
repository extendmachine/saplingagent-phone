package org.saplingagent.android;

import java.util.Objects;

public final class PhoneOverlayStateTest {
    public static void main(String[] args) {
        PhoneOverlayState state = new PhoneOverlayState();
        // Nothing to show before the AI uses the phone, even while it runs.
        state.runs(1, 0);
        check(!state.visible() && !state.watching(), "idle");

        check(state.begin("Maps", "Tap", null, 10), "first action allowed");
        check(state.visible(), "shown while the AI acts in another app");
        same(state.app(), "Maps");
        same(state.headline(), "Tap");
        same(state.detail(), null);
        state.finish(20);
        same(state.headline(), null);
        same(state.detail(), "✓ Tap");

        // The AI's own words come first, the action behind them below; an unknown app keeps the last name.
        state.begin(null, "Enter text", "Looking for a café", 30);
        same(state.app(), "Maps");
        same(state.headline(), "Looking for a café");
        same(state.detail(), "Enter text");
        state.finish(40);
        state.begin(null, "Swipe up", null, 50);
        same(state.detail(), "✓ Enter text");

        // Hidden in the app itself and when turned off in settings; phone control goes on.
        state.setAppOnScreen(true);
        check(!state.visible(), "hidden in the app");
        state.setAppOnScreen(false);
        state.setEnabled(false);
        check(!state.visible(), "hidden when turned off");
        check(state.begin(null, "Tap", null, 60), "actions allowed when turned off");
        state.finish(60);
        state.setEnabled(true);
        state.finish(60);
        check(state.visible(), "shown again");

        // Ends with the AI run, or some time after the status becomes unreadable.
        state.runs(null, 60 + PhoneOverlayState.UNKNOWN_LIMIT_MS);
        check(state.visible(), "kept for a short status gap");
        state.runs(null, 61 + PhoneOverlayState.UNKNOWN_LIMIT_MS);
        check(!state.visible(), "closed without a status");
        state.begin("Mail", "Tap", null, 70_000);
        same(state.detail(), null);
        state.finish(70_001);
        state.runs(0, 70_002);
        check(!state.visible() && !state.watching(), "closed when the AI finished");

        // Stop refuses every further action until no AI run is left.
        state.begin("Mail", "Tap", null, 80_000);
        state.stop();
        state.finish(80_001);
        check(!state.visible() && state.blocked() && state.watching(), "stopped");
        check(!state.begin("Mail", "Tap", null, 80_002), "refused after Stop");
        state.runs(1, 80_003);
        state.runs(null, 900_000);
        check(state.blocked(), "still refused while the AI runs");
        state.runs(0, 900_001);
        check(!state.blocked() && state.begin("Mail", "Tap", null, 900_002), "allowed in the next run");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void same(String actual, String expected) {
        if (!Objects.equals(actual, expected)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
