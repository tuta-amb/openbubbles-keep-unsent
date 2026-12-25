package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Uses the real warning label composable with synthetic data on an offline test emulator. */
public final class CaptionSmoke extends Instrumentation {
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            result.putString("OB_CAPTION_PIXELS", renderCaptionAndCheckColor());
            checkBubbleColor();
            result.putString("OB_CAPTION_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private String renderCaptionAndCheckColor() throws Exception {
        Context target = getTargetContext();
        Intent intent = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
        require(intent != null, "test target has no launcher");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = startActivitySync(intent);
        ClassLoader loader = activity.getClassLoader();
        Class<?> composeView = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> function = loader.loadClass("kotlin.jvm.functions.Function2");
        Class<?> view = loader.loadClass("com.localob.messaging.app.messaging.ConversationViewScreenKt");
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        Method caption = view.getDeclaredMethod("UnsentPartCaption", boolean.class, String.class, composer, int.class);
        caption.setAccessible(true);
        AtomicReference<Throwable> problem = new AtomicReference<>();
        AtomicBoolean composed = new AtomicBoolean();
        Object body = Proxy.newProxyInstance(loader, new Class<?>[]{function}, (proxy, method, args) -> {
            if ("invoke".equals(method.getName())) {
                try { caption.invoke(null, false, null, args[0], 0); composed.set(true); }
                catch (Throwable error) { problem.compareAndSet(null, error); }
                return unit;
            }
            if ("toString".equals(method.getName())) return "offline caption fixture";
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("equals".equals(method.getName())) return proxy == args[0];
            throw new UnsupportedOperationException(method.getName());
        });
        Class<?> composables = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt");
        Method wrap = composables.getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        Object captionContent = wrap.invoke(null, 85017511, true, body);
        Class<?> contactsApi = loader.loadClass("com.localob.messaging.app.messaging.AppContacts");
        Class<?> contactsKt = loader.loadClass("com.localob.messaging.app.messaging.AppContactsKt");
        Class<?> stateFlowKt = loader.loadClass("kotlinx.coroutines.flow.StateFlowKt");
        Object emptyContact = stateFlowKt.getMethod("MutableStateFlow", Object.class).invoke(null, new Object[]{null});
        Object emptyBook = Proxy.newProxyInstance(loader, new Class<?>[]{contactsApi}, (proxy, method, args) -> {
            if ("contactFor".equals(method.getName())) return emptyContact;
            if ("toString".equals(method.getName())) return "synthetic empty address book";
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("equals".equals(method.getName())) return proxy == args[0];
            throw new UnsupportedOperationException(method.getName());
        });
        Class<?> local = loader.loadClass("androidx.compose.runtime.ProvidableCompositionLocal");
        Class<?> provided = loader.loadClass("androidx.compose.runtime.ProvidedValue");
        Class<?> localKt = loader.loadClass("androidx.compose.runtime.CompositionLocalKt");
        Method provides = local.getMethod("provides", Object.class);
        Object bookValue = provides.invoke(contactsKt.getMethod("getLocalContacts").invoke(null), emptyBook);
        Class<?> labels = loader.loadClass("com.localob.messaging.app.messaging.TranscriptLabelsKt");
        java.lang.reflect.Field wallpaperTint = labels.getDeclaredField("LocalTranscriptLabelColor");
        wallpaperTint.setAccessible(true);
        Class<?> color = loader.loadClass("androidx.compose.ui.graphics.Color");
        Object black = color.getMethod("box-impl", long.class).invoke(null, 0xff00000000000000L);
        Object tintValue = provides.invoke(wallpaperTint.get(null), black);
        Object values = java.lang.reflect.Array.newInstance(provided, 2);
        java.lang.reflect.Array.set(values, 0, bookValue);
        java.lang.reflect.Array.set(values, 1, tintValue);
        Method provider = localKt.getMethod("CompositionLocalProvider", values.getClass(), function, composer, int.class);
        Object rootBody = Proxy.newProxyInstance(loader, new Class<?>[]{function}, (proxy, method, args) -> {
            if ("invoke".equals(method.getName())) {
                try { provider.invoke(null, values, captionContent, args[0], 0); }
                catch (Throwable error) { problem.compareAndSet(null, error); }
                return unit;
            }
            if ("toString".equals(method.getName())) return "offline fixture with synthetic composition locals";
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("equals".equals(method.getName())) return proxy == args[0];
            throw new UnsupportedOperationException(method.getName());
        });
        Object content = wrap.invoke(null, 85017512, true, rootBody);
        AtomicReference<View> targetView = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                FrameLayout surface = new FrameLayout(activity);
                surface.setBackgroundColor(Color.WHITE);
                View render = (View) composeView.getConstructor(Context.class).newInstance(activity);
                composeView.getMethod("setContent", function).invoke(render, content);
                surface.addView(render, new FrameLayout.LayoutParams(-1, -2));
                activity.addContentView(surface, new FrameLayout.LayoutParams(-1, -2));
                surface.bringToFront();
                targetView.set(surface);
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        AtomicReference<Bitmap> frame = new AtomicReference<>();
        for (int attempt = 0; attempt < 30 && frame.get() == null; attempt++) {
            if (problem.get() != null) throw new AssertionError("caption did not compose", problem.get());
            runOnMainSync(() -> {
                View viewUnderTest = targetView.get();
                if (!composed.get() || viewUnderTest == null || !viewUnderTest.isShown() ||
                    viewUnderTest.getWidth() < 1 || viewUnderTest.getHeight() < 1) return;
                Bitmap pixels = Bitmap.createBitmap(viewUnderTest.getWidth(), viewUnderTest.getHeight(), Bitmap.Config.ARGB_8888);
                viewUnderTest.draw(new Canvas(pixels));
                frame.set(pixels);
            });
            if (frame.get() == null) SystemClock.sleep(150);
        }
        Bitmap rendered = frame.get();
        require(rendered != null, "caption fixture did not attach, compose and lay out");
        int redPixels = 0, minX = rendered.getWidth(), maxX = 0, minY = rendered.getHeight(), maxY = 0;
        for (int y = 0; y < rendered.getHeight(); y++) {
            for (int x = 0; x < rendered.getWidth(); x++) {
                int rgb = rendered.getPixel(x, y);
                if (Color.red(rgb) >= Color.green(rgb) + 35 && Color.red(rgb) >= Color.blue(rgb) + 35) {
                    redPixels++;
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        require(redPixels == 0, "caption is still tinted red, red pixels " + redPixels);
        for (int y = 0; y < rendered.getHeight(); y++) {
            for (int x = 0; x < rendered.getWidth(); x++) {
                if (Color.red(rendered.getPixel(x, y)) < 128) {
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        require(maxX > minX && maxY > minY, "caption drew no text");
        // Only the synthetic label is recorded, never the actual app window or a user's message.
        Bitmap proof = Bitmap.createBitmap(rendered, minX, minY, maxX - minX + 1, maxY - minY + 1);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        proof.compress(Bitmap.CompressFormat.PNG, 100, png);
        String encoded = android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
        proof.recycle();
        rendered.recycle();
        return encoded;
    }

    /** Composes the real patched bubbleFillColor inside and outside the red wrapper. */
    private void checkBubbleColor() throws Exception {
        Context target = getTargetContext();
        Intent intent = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
        Activity activity = startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ClassLoader loader = activity.getClassLoader();
        Class<?> composeView = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> function = loader.loadClass("kotlin.jvm.functions.Function2");
        Method fill = loader.loadClass("com.localob.messaging.app.theme.MessagingThemeKt")
            .getMethod("bubbleFillColor", boolean.class, boolean.class, composer, int.class, int.class);
        Class<?> tint = loader.loadClass("lol.stag.ob.runtime.UnsentTint");
        Method contains = tint.getMethod("contains", java.util.Set.class, Object.class, boolean.class);
        Method wrapper = tint.getMethod("wrap", function);
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        Method lambda = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        AtomicReference<Throwable> problem = new AtomicReference<>();
        long[] seen = new long[3];
        Object[] content = new Object[3];
        for (int i = 0; i < 3; i++) {
            final int index = i;
            Object body = Proxy.newProxyInstance(loader, new Class<?>[]{function}, (proxy, method, args) -> {
                if (!"invoke".equals(method.getName())) return "equals".equals(method.getName()) ? (Object) (proxy == args[0])
                    : "hashCode".equals(method.getName()) ? (Object) System.identityHashCode(proxy) : "bubble color fixture";
                try { seen[index] = (Long) fill.invoke(null, false, false, args[0], 0, 0); }
                catch (Throwable error) { problem.compareAndSet(null, error); }
                return unit;
            });
            content[i] = lambda.invoke(null, 85017520 + i, true, body);
        }
        runOnMainSync(() -> {
            try {
                // 0: retracted incoming, 1: not retracted, 2: retracted but sent by this user.
                java.util.Set<Integer> retracted = java.util.Collections.singleton(0);
                for (int i = 0; i < 3; i++) {
                    contains.invoke(null, retracted, i == 1 ? 1 : 0, i == 2);
                    View view = (View) composeView.getConstructor(Context.class).newInstance(activity);
                    composeView.getMethod("setContent", function).invoke(view, wrapper.invoke(null, content[i]));
                    activity.addContentView(view, new FrameLayout.LayoutParams(-1, -2));
                }
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        for (int attempt = 0; attempt < 30 && (seen[0] == 0 || seen[1] == 0 || seen[2] == 0); attempt++)
            SystemClock.sleep(150);
        if (problem.get() != null) throw new AssertionError("bubble color did not compose", problem.get());
        int marked = (int) (seen[0] >>> 32);
        require(marked == 0xFFFFB4AB || marked == 0xFF8C1D18, "unsent bubble is not red: " + Long.toHexString(seen[0]));
        require(seen[1] != seen[0] && seen[1] == seen[2], "red leaked to a bubble that was not unsent by someone else");
    }

    private static void require(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
