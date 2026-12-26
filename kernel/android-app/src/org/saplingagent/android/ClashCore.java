package org.saplingagent.android;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The Clash core (clash/core). Loaded only in the VPN's and the AI link's own processes. */
final class ClashCore {
    static { System.loadLibrary("saplingclash"); }

    private ClashCore() { }

    private static native byte[] call(byte[] request);

    /** Called by the core for each of its own connections, which must not enter the VPN again. */
    static boolean protect(int descriptor) {
        if (AiLinkService.here) {
            // Past the user's own VPN when that is on. Android refuses without one, which does no harm.
            new android.net.VpnService().protect(descriptor);
            return true;
        }
        ClashVpnService service = ClashVpnService.current;
        return service != null && service.protect(descriptor);
    }

    static byte[] raw(byte[] request) { return call(request); }

    static void ask(JSONObject request) throws IOException {
        try {
            JSONObject answer = new JSONObject(new String(call(request.toString().getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
            if (answer.has("error")) throw new IOException(answer.getString("error"));
        } catch (JSONException impossible) {
            throw new IOException(impossible);
        }
    }
}
