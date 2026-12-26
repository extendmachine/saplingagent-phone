package org.saplingagent.android;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;

/**
 * The encrypted link of a signed-in user to the AI server (clash/core/link.go). It is no Android VPN:
 * only requests to its port on 127.0.0.1 use it, so all other traffic of the phone stays as it is and
 * the user's own VPN keeps working. Its own process keeps a failure of the core away from the project.
 */
public final class AiLinkService extends Service {
    static volatile boolean here;

    @Override public void onCreate() {
        super.onCreate();
        here = true;
    }

    @Override public IBinder onBind(Intent intent) { return control; }

    @Override public void onDestroy() {
        super.onDestroy();
        Process.killProcess(Process.myPid());
    }

    /** Requests of {@link AiLink}. The private key only crosses here and is never written to a file. */
    private final Binder control = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
            if (code != FIRST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags);
            if (Binder.getCallingUid() != Process.myUid()) throw new SecurityException("Only this app.");
            reply.writeByteArray(ClashCore.raw(data.createByteArray()));
            return true;
        }
    };
}
