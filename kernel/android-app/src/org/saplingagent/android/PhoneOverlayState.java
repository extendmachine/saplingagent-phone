package org.saplingagent.android;

/**
 * What the floating window shows and when, without Android types so it can be tested on a computer.
 * A session starts with the AI's first phone action and ends when no AI run is left.
 */
final class PhoneOverlayState {
    /** Without a readable AI status the window stays at most this long after the last action. */
    static final long UNKNOWN_LIMIT_MS = 60_000;

    private boolean session;
    private boolean blocked;
    private boolean enabled = true;
    private boolean appOnScreen;
    private int running;
    private long lastAction;
    private String app;
    private String purpose;
    private String step;
    private String previous;

    synchronized void setEnabled(boolean value) { enabled = value; }
    synchronized void setAppOnScreen(boolean value) { appOnScreen = value; }

    /** Returns false when the user pressed Stop; the action must not run. */
    synchronized boolean begin(String appLabel, String stepText, String purposeText, long now) {
        if (blocked) return false;
        if (!session) { step = null; previous = null; app = null; }
        session = true;
        running++;
        lastAction = now;
        if (appLabel != null) app = appLabel;
        if (step != null) previous = step;
        step = stepText;
        purpose = purposeText;
        return true;
    }

    synchronized void finish(long now) {
        if (running > 0) running--;
        lastAction = now;
    }

    synchronized void stop() {
        blocked = true;
        session = false;
    }

    /** @param runs active AI runs, or null when the project did not answer */
    synchronized void runs(Integer runs, long now) {
        if (runs == null) {
            if (running == 0 && now - lastAction > UNKNOWN_LIMIT_MS) session = false;
        } else if (runs == 0) {
            session = false;
            blocked = false;
        }
    }

    synchronized void reset() {
        session = false;
        blocked = false;
    }

    synchronized boolean blocked() { return blocked; }
    /** The AI status decides something soon, so it is worth asking for it more often. */
    synchronized boolean watching() { return session || blocked; }
    synchronized boolean visible() { return session && enabled && !appOnScreen; }
    synchronized String app() { return app; }
    /** The AI's own words for the current action if it gave any, else the action; null between actions. */
    synchronized String headline() { return running == 0 ? null : purpose != null ? purpose : step; }

    /** The line below: the action behind the AI's words, or the last finished action. */
    synchronized String detail() {
        if (running == 0) return step == null ? null : "✓ " + step;
        if (purpose != null) return step;
        return previous == null ? null : "✓ " + previous;
    }
}
