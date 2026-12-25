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
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

/** Tests installed patch code and renders the four real native rows with offline synthetic chats. */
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

    private String render(Activity activity, ClassLoader loader, Class<?> settings, Class<?> chat,
                          Object first, Object unit) throws Exception {
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> composeView = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> function = loader.loadClass("kotlin.jvm.functions.Function2");
        Method wrap = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        String[] titles = { "typingDefaultRow", "linkPreviewRow", "typingChatRow", "wallpaperRow" };
        int[] calls = new int[titles.length];
        AtomicReference<LinearLayout> surface = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                LinearLayout rows = new LinearLayout(activity);
                rows.setOrientation(LinearLayout.VERTICAL);
                rows.setBackgroundColor(Color.WHITE);
                for (int i = 0; i < titles.length; i++) {
                    final int index = i;
                    Method row = i < 2 ? settings.getMethod(titles[i], composer) : settings.getMethod(titles[i], chat, composer);
                    Object body = Proxy.newProxyInstance(loader, new Class<?>[] { function }, (p, m, args) -> {
                        if ("invoke".equals(m.getName())) {
                            try {
                                if (index < 2) row.invoke(null, args[0]);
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
