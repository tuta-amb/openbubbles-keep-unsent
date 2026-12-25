package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

/** Uses the real warning label composable with synthetic data on an offline test emulator. */
public final class CaptionSmoke extends Instrumentation {
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            renderCaptionAndCheckColor();
            result.putString("OB_CAPTION_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void renderCaptionAndCheckColor() throws Exception {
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
        Object body = Proxy.newProxyInstance(loader, new Class<?>[]{function}, (proxy, method, args) -> {
            if ("invoke".equals(method.getName())) {
                try { caption.invoke(null, false, null, args[0], 0); }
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
        runOnMainSync(() -> {
            try {
                FrameLayout surface = new FrameLayout(activity);
                surface.setBackgroundColor(Color.WHITE);
                View render = (View) composeView.getConstructor(Context.class).newInstance(activity);
                composeView.getMethod("setContent", function).invoke(render, content);
                surface.addView(render, new FrameLayout.LayoutParams(-1, -2));
                activity.setContentView(surface);
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        Rect bounds = new Rect();
        for (int attempt = 0; attempt < 30; attempt++) {
            if (problem.get() != null) throw new AssertionError("caption did not compose", problem.get());
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText("Unknown unsent a message")) {
                    if (!"Unknown unsent a message".contentEquals(node.getText() == null ? "" : node.getText())) continue;
                    node.getBoundsInScreen(bounds);
                    break;
                }
            }
            if (!bounds.isEmpty()) break;
            SystemClock.sleep(150);
        }
        require(!bounds.isEmpty(), "incoming unsent warning was not visible in the synthetic fixture");
        Bitmap captured = getUiAutomation().takeScreenshot();
        require(captured != null, "Android could not capture the fixture display");
        Bitmap screenshot = captured.copy(Bitmap.Config.ARGB_8888, false);
        captured.recycle();
        require(screenshot != null, "Android could not read the fixture pixels");
        require(bounds.intersect(0, 0, screenshot.getWidth(), screenshot.getHeight()), "warning bounds were off screen");
        int redPixels = 0;
        for (int y = bounds.top; y < bounds.bottom; y++) {
            for (int x = bounds.left; x < bounds.right; x++) {
                int rgb = screenshot.getPixel(x, y);
                if (Color.red(rgb) >= Color.green(rgb) + 35 && Color.red(rgb) >= Color.blue(rgb) + 35) {
                    redPixels++;
                }
            }
        }
        screenshot.recycle();
        require(redPixels >= 20, "warning area did not contain red text on the plain fixture backdrop");
    }

    private static void require(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
