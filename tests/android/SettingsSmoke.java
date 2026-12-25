package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

/** Tests installed patch code and renders the eight native rows with offline synthetic chats. */
public final class SettingsSmoke extends Instrumentation {
    private final AtomicReference<Throwable> uiFailure = new AtomicReference<>();

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Intent launcher = getTargetContext().getPackageManager()
                .getLaunchIntentForPackage(getTargetContext().getPackageName());
            require(launcher != null, "missing launcher");
            Activity activity = startActivitySync(launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ClassLoader loader = activity.getClassLoader();
            Class<?> chat = loader.loadClass("com.localob.messaging.backend.domain.Chat");
            Class<?> settings = loader.loadClass("lol.stag.ob.runtime.DisplaySettings");
            Class<?> continuation = loader.loadClass("kotlin.coroutines.Continuation");
            Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
            SharedPreferences prefs = activity.getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE);
            require(prefs.edit().clear().commit(), "fixture preferences could not reset");
            Method send = settings.getMethod("sendTyping", chat);
            Method wallpaper = settings.getMethod("wallpaperFor", String.class, chat);
            Method showCards = settings.getMethod("showLinkPreviews");
            Method override = settings.getDeclaredMethod("setTypingFor", String.class, int.class);
            Method toggle = settings.getDeclaredMethod("setToggle", String.class, boolean.class);
            override.setAccessible(true);
            toggle.setAccessible(true);
            Object other = syntheticChat(loader, chat, "offline-other", null);
            Object first = syntheticChat(loader, chat, "offline-first", routed -> {
                require(Boolean.TRUE.equals(send.invoke(null, routed)), "merged preference didn't reach its target");
                require(Boolean.FALSE.equals(send.invoke(null, other)), "merged preference escaped to another chat");
                return unit;
            });
            runOnMainSync(() -> {
                try {
                    require(Boolean.FALSE.equals(send.invoke(null, first)), "typing not opt-in on a clean install");
                    require(Boolean.FALSE.equals(showCards.invoke(null)), "link previews changed the v0.1 default");
                    require("wall".equals(wallpaper.invoke(null, "wall", first)), "wallpaper not visible by default");
                    Object direct = loader.loadClass("com.localob.messaging.backend.db.Chat").getConstructor().newInstance();
                    require(chat.getMethod("setTyping", boolean.class, continuation).invoke(direct, true, null) == unit,
                        "native outgoing typing entry point didn't short-circuit while off");

                    toggle.invoke(null, "typing_default", true);
                    override.invoke(null, "offline-first", 2);
                    require(Boolean.FALSE.equals(send.invoke(null, first)), "explicit Off did not override On");
                    require(Boolean.TRUE.equals(send.invoke(null, other)), "global default did not apply to other chat");
                    override.invoke(null, "offline-first", 0);
                    require(!prefs.contains("typing_chat:offline-first"), "Default was stored as an override");
                    require(Boolean.TRUE.equals(send.invoke(null, first)), "Default did not restore inheritance");
                    toggle.invoke(null, "typing_default", false);
                    override.invoke(null, "offline-first", 1);
                    require(Boolean.TRUE.equals(send.invoke(null, first)), "explicit On did not override Off");
                    override.invoke(null, "offline-first", 2);
                    require(settings.getMethod("mergedTyping", chat, boolean.class, continuation)
                        .invoke(null, first, true, null) == unit, "merged typing did not preserve result");
                    require(Boolean.FALSE.equals(send.invoke(null, first)), "merged routing exception was not removed");

                    toggle.invoke(null, "hide_wallpaper:offline-first", true);
                    require(wallpaper.invoke(null, "wall", first) == null, "chat did not hide wallpaper");
                    require("wall".equals(wallpaper.invoke(null, "wall", other)), "wallpaper hidden in wrong chat");
                    toggle.invoke(null, "hide_wallpaper:offline-first", false);
                    require("wall".equals(wallpaper.invoke(null, "wall", first)), "wallpaper did not return");
                    toggle.invoke(null, "link_previews", true);
                    require(Boolean.TRUE.equals(showCards.invoke(null)), "global link card switch did not turn on");
                    toggle.invoke(null, "link_previews", false);
                    require(Boolean.FALSE.equals(showCards.invoke(null)), "global link card switch did not turn off");
                    override.invoke(null, "offline-first", 0);
                    checkReceipts(loader, chat, prefs, first);
                    checkPrelude(loader);
                } catch (Throwable failure) { uiFailure.set(failure); }
            });
            if (uiFailure.get() != null) throw new AssertionError("Preference behavior", uiFailure.get());
            result.putString("OB_SETTINGS_PIXELS", render(activity, loader, settings, chat, first, unit));
            result.putString("OB_SETTINGS_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void checkReceipts(ClassLoader loader, Class<?> domainChat, SharedPreferences prefs,
                                      Object displayed) throws Exception {
        String backend = "com.localob.messaging.backend.";
        String rust = backend + "rust.";
        Class<?> chat = loader.loadClass(backend + "db.Chat");
        Class<?> event = loader.loadClass(rust + "MessageInst");
        Class<?> context = loader.loadClass(rust + "CertifiedContext");
        Class<?> session = loader.loadClass(rust + "SharedPushStateHandle");
        Class<?> modes = loader.loadClass("lol.stag.ob.runtime.ReceiptModes");
        Class<?> manual = loader.loadClass("lol.stag.ob.runtime.ManualReceipt");
        // Force ART method verification for the native side of both hooks too.
        loader.loadClass(backend + "rustpush.ReceiptSender").getDeclaredMethods();
        loader.loadClass(backend + "db.Chat$markRead$2").getDeclaredMethods();
        loader.loadClass("com.localob.messaging.app.settings.SettingsScreenKt").getDeclaredMethods();
        loader.loadClass("com.localob.messaging.app.messaging.ChatSettingsScreenKt").getDeclaredMethods();
        Method autoRead = modes.getMethod("autoRead", chat);
        Method notify = manual.getMethod("notifyDelivery", event, chat, boolean.class, context, session);
        Object first = chat.getConstructor().newInstance(), other = chat.getConstructor().newInstance();
        chat.getMethod("setGuid", String.class).invoke(first, "offline-first");
        chat.getMethod("setGuid", String.class).invoke(other, "offline-other");
        Method legacy = chat.getMethod("setAutoSendReadReceipts", Boolean.class);
        legacy.invoke(first, Boolean.FALSE);
        prefs.edit().putInt("receipt_mode", 3).apply();
        require(Boolean.FALSE.equals(autoRead.invoke(null, first)), "legacy Off was lost on upgrade");
        require(Boolean.TRUE.equals(autoRead.invoke(null, other)), "global Read did not apply to untouched chat");
        Method select = modes.getDeclaredMethod("select", domainChat, int.class);
        select.setAccessible(true);
        select.invoke(null, displayed, 0);
        require(prefs.getInt("receipt_mode_chat:offline-first", -1) == 0, "Follow did not override legacy value");
        require(Boolean.TRUE.equals(autoRead.invoke(null, first)), "Follow did not inherit global Read");
        legacy.invoke(first, Boolean.TRUE);
        select.invoke(null, displayed, 1);
        require(Boolean.FALSE.equals(autoRead.invoke(null, first)), "No receipts did not outweigh legacy On");
        require(Boolean.TRUE.equals(autoRead.invoke(null, other)), "No receipts leaked to another chat");
        Constructor<?> certifiedConstructor = context.getDeclaredConstructor(int.class, byte[].class,
            String.class, String.class, byte[].class, byte[].class);
        certifiedConstructor.setAccessible(true);
        Object syntheticContext = certifiedConstructor.newInstance(0, new byte[0], "fixture", "fixture", new byte[0], new byte[0]);
        require(Boolean.FALSE.equals(notify.invoke(null, null, first, true, syntheticContext, null)),
            "No receipts leaked delivery notification for the certified route");
        require(Boolean.TRUE.equals(notify.invoke(null, null, other, true, syntheticContext, null)),
            "another chat lost its normal delivery notification");
        require(Boolean.FALSE.equals(notify.invoke(null, null, other, false, syntheticContext, null)),
            "stock delivery suppression was turned back on");
        checkManualDelivery(loader, rust, chat, event, context, session, manual, first, other, notify);
        select.invoke(null, displayed, 2);
        require(Boolean.FALSE.equals(autoRead.invoke(null, first)), "Delivery only enabled automatic Read");
        require(Boolean.TRUE.equals(notify.invoke(null, null, first, true, syntheticContext, null)),
            "Delivery only suppressed stock delivered notification");
        select.invoke(null, displayed, 0);
        select.invoke(null, null, 1);
        require(Boolean.FALSE.equals(autoRead.invoke(null, other)), "global No receipts did not suppress Read");
        require(Boolean.FALSE.equals(notify.invoke(null, null, null, true, syntheticContext, null)),
            "global No receipts did not handle unknown chat");
        select.invoke(null, null, 2);
    }

    private static void checkManualDelivery(ClassLoader loader, String rust, Class<?> chat, Class<?> event,
                                            Class<?> certification, Class<?> session, Class<?> manual,
                                            Object first, Object other, Method notify) throws Exception {
        String guid = "9A500C88-F40D-452E-B320-A96D331998A7";
        Class<?> noHandle = loader.loadClass(rust + "NoHandle");
        Object marker = noHandle.getField("INSTANCE").get(null);
        Object sessionA = session.getConstructor(noHandle).newInstance(marker);
        Object sessionB = session.getConstructor(noHandle).newInstance(marker);
        Class<?> target = loader.loadClass(manual.getName() + "$Target");
        Constructor<?> makeTarget = target.getDeclaredConstructor(chat, String.class);
        makeTarget.setAccessible(true);
        Object actualTarget = makeTarget.newInstance(first, guid);
        Object wrongChat = makeTarget.newInstance(other, guid);
        Method match = manual.getDeclaredMethod("pendingFor", target, session, boolean.class);
        match.setAccessible(true);
        require(match.invoke(null, actualTarget, sessionA, false) == null,
            "manual delivery unexpectedly available for message history");

        Class<?> serviceType = loader.loadClass(rust + "MessageType");
        Object iMessage = loader.loadClass(rust + "MessageType$IMessage").getField("INSTANCE").get(null);
        Class<?> normal = loader.loadClass(rust + "NormalMessage");
        Object message = normal.getConstructor(java.util.List.class, String.class, String.class, String.class,
            serviceType, String.class, loader.loadClass(rust + "ExtensionApp"), loader.loadClass(rust + "LinkMeta"),
            boolean.class, loader.loadClass(rust + "ScheduleMode"), loader.loadClass(rust + "ShareProfileMessage"))
            .newInstance(Collections.emptyList(), null, null, null, iMessage, null, null, null, false, null, null);
        Class<?> pushType = loader.loadClass(rust + "PushChatMessage");
        Object push = loader.loadClass(rust + "PushChatMessage$Message").getConstructor(normal).newInstance(message);
        Constructor<?> makeEvent = event.getDeclaredConstructor(String.class, String.class,
            loader.loadClass(rust + "ConversationData"), pushType, long.class, java.util.List.class,
            boolean.class, boolean.class, certification);
        makeEvent.setAccessible(true);
        Object incoming = makeEvent.newInstance(guid, "fixture", null, push, 0L, null, true, false, null);
        require(Boolean.FALSE.equals(notify.invoke(null, incoming, first, true, null, sessionA)),
            "ordinary delivery was not held in No receipts");
        Object held = match.invoke(null, actualTarget, sessionA, false);
        require(held != null, "eligible delivery not available for manual action");
        require(match.invoke(null, wrongChat, sessionA, false) == null, "held delivery crossed chats");
        require(match.invoke(null, actualTarget, sessionB, false) == null, "held delivery crossed sessions");
        Field selected = manual.getDeclaredField("manualDelivery");
        selected.setAccessible(true);
        @SuppressWarnings("unchecked") ThreadLocal<Object> oneSend = (ThreadLocal<Object>) selected.get(null);
        oneSend.set(held);
        try {
            require(Boolean.TRUE.equals(notify.invoke(null, incoming, first, true, null, sessionA)),
                "manual opt-in did not authorize its original ordinary route");
            require(Boolean.FALSE.equals(notify.invoke(null, incoming, other, true, null, sessionA)),
                "manual opt-in leaked to a different route");
            require(Boolean.FALSE.equals(notify.invoke(null, incoming, first, true, null, sessionB)),
                "manual opt-in leaked to a different session");
        } finally { oneSend.remove(); }
        require(match.invoke(null, actualTarget, sessionA, true) == held &&
                match.invoke(null, actualTarget, sessionA, true) == null,
            "manual delivery could be consumed twice");
        Field pending = manual.getDeclaredField("pending");
        pending.setAccessible(true);
        require(((Map<?, ?>) pending.get(null)).isEmpty(), "fixture left a queued delivery behind");
    }

    private static void checkPrelude(ClassLoader loader) throws Exception {
        Class<?> patch = loader.loadClass("lol.stag.ob.runtime.ScheduledTyping");
        Method before = patch.getDeclaredMethod("startTime", long.class, int.class);
        Method test = patch.getDeclaredMethod("canStart", long.class, long.class, long.class);
        before.setAccessible(true);
        test.setAccessible(true);
        long due = 1_000_000L;
        for (int delay : new int[]{7000, 7650, 9400, 12000}) {
            long start = (Long) before.invoke(null, due, delay);
            require(start == due - delay && Boolean.TRUE.equals(test.invoke(null, start, start, due)),
                "a valid prelude was not allowed at its planned time");
            require(Boolean.FALSE.equals(test.invoke(null, start - 1, start, due)), "prelude started before its window");
            require(Boolean.FALSE.equals(test.invoke(null, start + 651, start, due)), "late prelude would not be skipped");
            require(Boolean.FALSE.equals(test.invoke(null, due, start, due)), "prelude would start at send time");
        }
    }

    private String render(Activity activity, ClassLoader loader, Class<?> settings, Class<?> chat,
                          Object first, Object unit) throws Exception {
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> composeView = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> function = loader.loadClass("kotlin.jvm.functions.Function2");
        Method wrap = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        Class<?> modes = loader.loadClass("lol.stag.ob.runtime.ReceiptModes");
        Class<?> prelude = loader.loadClass("lol.stag.ob.runtime.ScheduledTyping");
        Class<?> function0 = loader.loadClass("kotlin.jvm.functions.Function0");
        Object noOp = Proxy.newProxyInstance(loader, new Class<?>[] { function0 }, (proxy, method, args) ->
            "invoke".equals(method.getName()) ? unit : objectMethod(proxy, method, args));
        String[] titles = { "typingDefaultRow", "linkPreviewRow", "globalRow", "typingChatRow", "wallpaperRow", "chatRow", "renderRow", "wifiDownloadRow" };
        int[] calls = new int[titles.length];
        AtomicReference<LinearLayout> surface = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                LinearLayout rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setBackgroundColor(Color.WHITE);
                for (int i = 0; i < titles.length; i++) {
                    final int index = i;
                    Class<?> owner = i == 2 || i == 5 ? modes : settings;
                    Method row = i == 6 ? prelude.getMethod(titles[i], boolean.class, function0, composer) :
                        i < 3 || i == 7 ? owner.getMethod(titles[i], composer) : owner.getMethod(titles[i], chat, composer);
                    Object body = Proxy.newProxyInstance(loader, new Class<?>[] { function }, (p, m, args) -> {
                        if ("invoke".equals(m.getName())) {
                            try {
                                if (index == 6) row.invoke(null, true, noOp, args[0]);
                                else if (index < 3 || index == 7) row.invoke(null, args[0]);
                                else row.invoke(null, first, args[0]);
                                calls[index]++;
                            } catch (Throwable error) { uiFailure.compareAndSet(null, error); }
                            return unit;
                        }
                        return objectMethod(p, m, args);
                    });
                    View view = (View) composeView.getConstructor(Context.class).newInstance(activity);
                    composeView.getMethod("setContent", function).invoke(view, wrap.invoke(null, 93286400 + i, true, body));
                    rows.addView(view, new LinearLayout.LayoutParams(-1, -2));
                }
                activity.addContentView(rows, new LinearLayout.LayoutParams(-1, -2));
                rows.bringToFront();
                surface.set(rows);
            } catch (Throwable failure) { uiFailure.compareAndSet(null, failure); }
        });
        AtomicReference<Bitmap> frame = new AtomicReference<>();
        for (int i = 0; i < 35 && frame.get() == null; i++) {
            if (uiFailure.get() != null) throw new AssertionError("Could not render settings rows", uiFailure.get());
            runOnMainSync(() -> {
                LinearLayout view = surface.get();
                if (view == null || !view.isShown() || view.getWidth() == 0 || view.getHeight() == 0) return;
                for (int called : calls) if (called == 0) return;
                Bitmap framePixels = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                view.draw(new Canvas(framePixels));
                frame.set(framePixels);
            });
            if (frame.get() == null) SystemClock.sleep(160);
        }
        Bitmap source = frame.get();
        require(source != null, "settings did not attach, compose and draw");
        int nonwhite = 0;
        for (int y = 0; y < source.getHeight(); y += 4) for (int x = 0; x < source.getWidth(); x += 4)
            if (source.getPixel(x, y) != Color.WHITE) nonwhite++;
        require(nonwhite > 40, "settings bitmap was blank");
        int width = Math.min(640, source.getWidth());
        Bitmap cropped = Bitmap.createScaledBitmap(source, width, source.getHeight() * width / source.getWidth(), true);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        cropped.compress(Bitmap.CompressFormat.PNG, 100, png);
        if (cropped != source) cropped.recycle();
        source.recycle();
        return android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private interface Dispatch { Object send(Object target) throws Exception; }
    private static Object syntheticChat(ClassLoader loader, Class<?> chat, String guid, Dispatch dispatch) {
        return Proxy.newProxyInstance(loader, new Class<?>[] { chat }, (p, m, args) -> {
            if ("getGuid".equals(m.getName())) return guid;
            if ("getReadReceiptsFlow".equals(m.getName())) {
                return Proxy.newProxyInstance(loader, new Class<?>[] { m.getReturnType() }, (flow, method, arguments) -> {
                    if ("getValue".equals(method.getName())) return Boolean.FALSE;
                    return objectMethod(flow, method, arguments);
                });
            }
            if ("setTyping".equals(m.getName()) && dispatch != null) return dispatch.send(p);
            return objectMethod(p, m, args);
        });
    }
    private static Object objectMethod(Object proxy, Method method, Object[] args) {
        if ("equals".equals(method.getName())) return proxy == args[0];
        if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
        if ("toString".equals(method.getName())) return "offline settings fixture";
        throw new UnsupportedOperationException(method.getName());
    }
    private static void require(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
