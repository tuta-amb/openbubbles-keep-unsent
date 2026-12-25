package lol.stag.ob.runtime;

import android.content.Context;
import android.net.ConnectivityManager;
import com.localob.messaging.backend.domain.Attachment;
import com.localob.messaging.backend.prefs.SetupPrefs;
import com.localob.messaging.backend.rustpush.RustSession;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineStart;

/** Narrows the stock automatic download switch by network. Never blocks a download the user asks for. */
public final class AutoDownload {
    // ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED and NetworkCapabilities transports.
    private static final int SAVER_OFF = 1, WIFI = 1, ETHERNET = 3;

    private AutoDownload() {}

    static boolean decide(boolean stock, boolean dataSaver, boolean wifiOnly, boolean unmeteredWifi) {
        return stock && !dataSaver && (!wifiOnly || unmeteredWifi);
    }

    /** Takes the stock setting and returns whether to fetch without being asked. */
    public static boolean allowed(boolean stock) {
        if (!stock) return false;
        try {
            Context context = DisplaySettings.app();
            ConnectivityManager network = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            // Newer than the Java compile stubs, so looked up by name. Every supported Android has them.
            int saver = (Integer) ConnectivityManager.class.getMethod("getRestrictBackgroundStatus").invoke(network);
            return decide(true, saver != SAVER_OFF, DisplaySettings.downloadWifiOnly(), unmeteredWifi(network));
        } catch (Exception unknown) {
            // If the network cannot be read, wait for a tap instead of spending data.
            return false;
        }
    }

    private static boolean unmeteredWifi(ConnectivityManager network) throws Exception {
        if (network.isActiveNetworkMetered()) return false;
        Object active = ConnectivityManager.class.getMethod("getActiveNetwork").invoke(network);
        if (active == null) return false;
        Object capabilities = ConnectivityManager.class
            .getMethod("getNetworkCapabilities", Class.forName("android.net.Network")).invoke(network, active);
        if (capabilities == null) return false;
        java.lang.reflect.Method transport = capabilities.getClass().getMethod("hasTransport", int.class);
        return (Boolean) transport.invoke(capabilities, WIFI) || (Boolean) transport.invoke(capabilities, ETHERNET);
    }

    /**
     * For the two places where the stock app has no tap to download: voice messages and photo stacks.
     * Returns true when this tap started a fetch.
     */
    public static boolean fetch(Attachment attachment) {
        if (attachment == null || attachment.getLocalPathFlow().getValue() != null) return false;
        // While automatic download would run, leave the stock behaviour alone and do not fetch twice.
        if (allowed(SetupPrefs.INSTANCE.getAutoDownloadAttachments())) return false;
        BuildersKt.launch(RustSession.INSTANCE.getScope(), EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
            (scope, next) -> {
                Continuation<Boolean> result = new Continuation<Boolean>() {
                    @Override public CoroutineContext getContext() { return next.getContext(); }
                    @Override public void resumeWith(Object value) {
                        try { ResultKt.throwOnFailure(value); }
                        catch (Exception ignored) { /* The bubble keeps its placeholder; tap again. */ }
                        next.resumeWith(Unit.INSTANCE);
                    }
                };
                try {
                    Object done = attachment.download(result);
                    return done instanceof Boolean ? Unit.INSTANCE : done;
                } catch (Exception ignored) { return Unit.INSTANCE; }
            });
        return true;
    }
}
