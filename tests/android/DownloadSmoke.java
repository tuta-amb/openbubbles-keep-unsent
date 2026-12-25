package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.io.FileInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

/** Offline proof that the patched reads follow Data Saver and the Wi-Fi option, and that taps still fetch. */
public final class DownloadSmoke extends Instrumentation {
    private static final String APP = "com.localob.messaging.";
    private static final String SCREENS = APP + "app.messaging.";
    private ClassLoader loader;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        boolean restored = false;
        try {
            loader = getTargetContext().getClassLoader();
            // Initialise every edited class so the runtime verifier checks the patched bytecode.
            for (String name : new String[]{
                    SCREENS + "AudioAttachmentBubbleKt$AudioAttachmentBubble$1$1",
                    SCREENS + "AudioAttachmentBubbleKt",
                    SCREENS + "ConversationViewScreenKt$AttachmentBubble$3$1",
                    SCREENS + "ConversationViewScreenKt$MediaStack$1$1",
                    SCREENS + "ConversationViewScreenKt",
                    SCREENS + "ChatContentSectionsKt",
                    SCREENS + "AppleLocationKt",
                    APP + "app.notifications.ChatNotifications",
                    APP + "app.settings.SettingsScreenKt"}) {
                Class.forName(name, true, loader);
            }
            Class<?> gate = Class.forName("lol.stag.ob.runtime.AutoDownload", true, loader);
            checkTable(gate);
            Method allowed = gate.getMethod("allowed", boolean.class);
            android.content.SharedPreferences prefs =
                getTargetContext().getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE);

            shell("cmd netpolicy set restrict-background false");
            prefs.edit().remove("download_wifi_only").commit();
            expectReads(true);
            require(!(Boolean) allowed.invoke(null, false), "stock off was overridden");

            // The runner is in airplane mode, so there is no Wi-Fi.
            prefs.edit().putBoolean("download_wifi_only", true).commit();
            expectReads(false);
            prefs.edit().remove("download_wifi_only").commit();

            shell("cmd netpolicy set restrict-background true");
            SystemClock.sleep(1000);
            expectReads(false);
            checkTaps();
            shell("cmd netpolicy set restrict-background false");
            restored = true;
            result.putString("OB_DOWNLOAD_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            if (!restored) try { shell("cmd netpolicy set restrict-background false"); } catch (Exception ignored) {}
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void checkTable(Class<?> gate) throws Exception {
        Method decide = gate.getDeclaredMethod("decide", boolean.class, boolean.class, boolean.class, boolean.class);
        decide.setAccessible(true);
        for (int bits = 0; bits < 16; bits++) {
            boolean stock = (bits & 1) != 0, saver = (bits & 2) != 0, only = (bits & 4) != 0, wifi = (bits & 8) != 0;
            boolean expected = stock && !saver && (!only || wifi);
            require((Boolean) decide.invoke(null, stock, saver, only, wifi) == expected, "policy row " + bits);
        }
    }

    /** Calls the three patched UI-state reads with a stock setting of "on". */
    private void expectReads(boolean expected) throws Exception {
        Class<?> state = loader.loadClass("androidx.compose.runtime.State");
        Object on = Proxy.newProxyInstance(loader, new Class<?>[]{state}, (p, m, a) ->
            m.getName().equals("getValue") ? Boolean.TRUE : object(p, m.getName(), a));
        String[][] reads = {{"ChatContentSectionsKt", "MediaThumbnail$lambda$2"},
            {"ChatContentSectionsKt", "FullScreenMedia$lambda$2"}, {"AppleLocationKt", "LocationBubble$lambda$2"}};
        for (String[] read : reads) {
            Method method = loader.loadClass(SCREENS + read[0]).getDeclaredMethod(read[1], state);
            method.setAccessible(true);
            require((Boolean) method.invoke(null, on) == expected, read[1] + " should be " + expected);
        }
    }

    private void checkTaps() throws Exception {
        for (String[] tap : new String[][]{{"ConversationViewScreenKt", "MediaStack$lambda$14$10$0$0$1$8$0"},
                {"AudioAttachmentBubbleKt", "AudioAttachmentBubble$lambda$21$0"}}) {
            AtomicInteger downloads = new AtomicInteger();
            Class<?> attachment = loader.loadClass(APP + "backend.domain.Attachment");
            Class<?> flow = loader.loadClass("kotlinx.coroutines.flow.StateFlow");
            Object nowhere = Proxy.newProxyInstance(loader, new Class<?>[]{flow}, (p, m, a) ->
                m.getName().equals("getValue") ? null : object(p, m.getName(), a));
            Object missing = Proxy.newProxyInstance(loader, new Class<?>[]{attachment}, (p, m, a) -> {
                if (m.getName().equals("getLocalPathFlow")) return nowhere;
                if (m.getName().equals("download")) { downloads.incrementAndGet(); return Boolean.TRUE; }
                if (m.getName().equals("getMimeType")) return "image/jpeg";
                return object(p, m.getName(), a);
            });
            Method method = null;
            for (Method candidate : loader.loadClass(SCREENS + tap[0]).getDeclaredMethods())
                if (candidate.getName().equals(tap[1])) method = candidate;
            require(method != null, "no tap handler " + tap[1]);
            method.setAccessible(true);
            Object[] arguments = new Object[method.getParameterTypes().length];
            for (int i = 0; i < arguments.length; i++) {
                Class<?> type = method.getParameterTypes()[i];
                if (type == attachment) arguments[i] = missing;
                else if (type == int.class) arguments[i] = 0;
            }
            // The voice handler's other arguments are live Compose objects; the fetch runs before they are read.
            try { method.invoke(null, arguments); }
            catch (java.lang.reflect.InvocationTargetException stock) {
                require(tap[0].startsWith("Audio"), "stack tap went on to the viewer: " + stock.getCause());
            }
            for (int i = 0; i < 20 && downloads.get() == 0; i++) SystemClock.sleep(100);
            require(downloads.get() == 1, tap[1] + " started " + downloads.get() + " downloads");
        }
    }

    private void shell(String command) throws Exception {
        ParcelFileDescriptor output = getUiAutomation().executeShellCommand(command);
        try (InputStream stream = new FileInputStream(output.getFileDescriptor())) {
            while (stream.read() >= 0) { }
        } finally {
            output.close();
        }
    }

    private static Object object(Object proxy, String name, Object[] args) {
        if ("equals".equals(name)) return proxy == args[0];
        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
        if ("toString".equals(name)) return "offline download fixture";
        throw new UnsupportedOperationException(name);
    }

    private static void require(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
