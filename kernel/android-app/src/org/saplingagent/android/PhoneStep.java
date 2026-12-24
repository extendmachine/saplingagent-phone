package org.saplingagent.android;

import org.json.JSONObject;

/** One phone action in words for the floating window. Typed text is never included. */
final class PhoneStep {
    private static final int MAX_LABEL = 24;
    private static final int MAX_PURPOSE = 80;
    /** App the action happens in, or null if unknown. */
    final String app;
    final String text;
    /** What the AI says it is doing, or null. */
    final String purpose;

    private PhoneStep(String app, String text, String purpose) {
        this.app = app;
        this.text = text;
        this.purpose = purpose;
    }

    /** Null for an action that is not known. */
    static PhoneStep of(PhoneControlService service, String action, JSONObject in) {
        String app = null;
        String text;
        switch (action) {
            case "screen": text = service.getString(R.string.step_screen); break;
            case "screenshot": text = service.getString(R.string.step_screenshot); break;
            case "tap": text = tap(service, in); break;
            case "swipe": text = service.getString(swipe(in)); break;
            case "scroll":
                text = service.getString("backward".equals(in.optString("direction")) ? R.string.step_scroll_back : R.string.step_scroll);
                break;
            case "type": text = service.getString(R.string.step_type); break;
            case "key": text = service.getString(key(in.optString("key"))); break;
            case "open":
                app = in.has("package") ? service.appLabel(in.optString("package")) : null;
                text = in.has("url") || app == null ? service.getString(in.has("url") ? R.string.step_open_link : R.string.step_open_app)
                    : service.getString(R.string.step_open, app);
                break;
            default: return null;
        }
        if (app == null) app = service.currentApp();
        return new PhoneStep(app, text, line(in.optString("purpose"), MAX_PURPOSE));
    }

    private static String tap(PhoneControlService service, JSONObject in) {
        boolean longPress = in.optBoolean("long", false);
        int node = in.optInt("node", -1);
        if (service.isInput(node)) return service.getString(R.string.step_tap_input);
        String label = line(service.label(node), MAX_LABEL);
        if (label == null) return service.getString(longPress ? R.string.step_hold : R.string.step_tap);
        return service.getString(longPress ? R.string.step_hold_label : R.string.step_tap_label, label);
    }

    private static int swipe(JSONObject in) {
        double across = in.optDouble("x2", 0) - in.optDouble("x1", 0);
        double down = in.optDouble("y2", 0) - in.optDouble("y1", 0);
        if (Math.abs(across) > Math.abs(down)) return across > 0 ? R.string.step_swipe_right : R.string.step_swipe_left;
        return down > 0 ? R.string.step_swipe_down : R.string.step_swipe_up;
    }

    private static int key(String name) {
        switch (name) {
            case "back": return R.string.step_back;
            case "home": return R.string.step_home;
            case "recents": return R.string.step_recents;
            case "notifications": return R.string.step_notifications;
            default: return R.string.step_quick_settings;
        }
    }

    /** One trimmed line of limited length, or null when empty. */
    static String line(String value, int limit) {
        if (value == null) return null;
        String text = value.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) return null;
        return text.codePointCount(0, text.length()) <= limit ? text
            : text.substring(0, text.offsetByCodePoints(0, limit)) + "…";
    }
}
