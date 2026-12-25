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
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Offline proof of the real selection menu, effect dialog, stock content runs and draft round trip. */
public final class InlineSmoke extends Instrumentation {
    private static final String APP = "com.localob.messaging.";
    private static final String COMPOSE = APP + "app.messaging.composer.";
    private static final String[] KINDS = {"BIG", "SMALL", "SHAKE", "NOD", "EXPLODE", "RIPPLE", "BLOOM", "JITTER"};
    private ClassLoader loader;
    private Class<?> stateClass;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            loader = getTargetContext().getClassLoader();
            stateClass = Class.forName(COMPOSE + "MessageComposerState", true, loader);
            Class.forName(COMPOSE + "MessageComposerBarKt", true, loader);
            AtomicReference<Throwable> problem = new AtomicReference<>();
            runOnMainSync(() -> {
                try { checkRuns(); } catch (Throwable error) { problem.set(error); }
            });
            if (problem.get() != null) throw problem.get();
            result.putString("OB_INLINE_PIXELS", selectAndChoose());
            result.putString("OB_INLINE_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private Object newState() throws Exception { return stateClass.getConstructor().newInstance(); }

    private void restore(Object state, String text, String annotations) throws Exception {
        Class<?> draft = loader.loadClass(APP + "backend.domain.ComposerDraft");
        stateClass.getMethod("restore", draft).invoke(state,
            draft.getConstructor(String.class, String.class).newInstance(text, annotations));
    }

    private List<?> runs(Object state) throws Exception {
        return (List<?>) stateClass.getMethod("toContentRuns").invoke(state);
    }

    /** "text/KIND" for effect runs, "text/-" for everything else. */
    private static List<String> describe(List<?> runs) throws Exception {
        List<String> values = new ArrayList<>();
        for (Object run : runs) {
            Object format = run.getClass().getMethod("getFormat").invoke(run);
            String kind = format.getClass().getName().endsWith("$Effect")
                ? String.valueOf(format.getClass().getMethod("getKind").invoke(format)) : "-";
            values.add(run.getClass().getMethod("getText").invoke(run) + "/" + kind);
        }
        return values;
    }

    private static void expect(List<String> actual, String... wanted) {
        require(actual.equals(java.util.Arrays.asList(wanted)), "runs were " + actual);
    }

    private void type(Object state, String before, String after, int cursor) throws Exception {
        Object field = stateClass.getMethod("getFieldState").invoke(state);
        loader.loadClass("androidx.compose.foundation.text.input.TextFieldStateKt")
            .getMethod("setTextAndPlaceCursorAtEnd", field.getClass(), String.class).invoke(null, field, after);
        long selection = ((long) cursor << 32) | cursor;
        stateClass.getMethod("onUserInput-h5sm0ck$local_ob_ui", CharSequence.class, CharSequence.class, long.class)
            .invoke(state, before, after, selection);
    }

    private void checkRuns() throws Exception {
        Object plain = newState();
        restore(plain, "say hello now", null);
        expect(describe(runs(plain)), "say hello now/-");

        Class<?> format = loader.loadClass(APP + "backend.domain.RunFormat");
        Class<?> mapper = loader.loadClass(APP + "backend.rustpush.OutgoingContentMapper");
        Method convert = mapper.getDeclaredMethod("toRust", format);
        convert.setAccessible(true);
        for (String kind : KINDS) {
            Object state = newState();
            restore(state, "say hello now", "{\"stagEffects\":[[4,9,\"" + kind + "\"]]}");
            List<?> built = runs(state);
            expect(describe(built), "say /-", "hello/" + kind, " now/-");
            Object run = built.get(1);
            Object nativeFormat = convert.invoke(mapper.getField("INSTANCE").get(null),
                run.getClass().getMethod("getFormat").invoke(run));
            require(nativeFormat.getClass().getName().endsWith("TextFormat$Effect")
                && kind.equals(String.valueOf(nativeFormat.getClass().getMethod("getV1").invoke(nativeFormat))),
                "native format for " + kind);

            // The draft keeps the range, and a second composer reads it back.
            Object draft = stateClass.getMethod("toDraft").invoke(state);
            Object again = newState();
            stateClass.getMethod("restore", draft.getClass()).invoke(again, draft);
            expect(describe(runs(again)), "say /-", "hello/" + kind, " now/-");
            // Editing a sent message carries the effect into the editor.
            Object editor = newState();
            stateClass.getMethod("loadForEdit", List.class).invoke(editor, built);
            expect(describe(runs(editor)), "say /-", "hello/" + kind, " now/-");

            stateClass.getMethod("clear").invoke(state);
            require(runs(state).isEmpty(), "clear kept runs");
        }

        Object state = newState();
        restore(state, "ha ha", "{\"stagEffects\":[[3,5,\"SHAKE\"]]}");
        runs(state);
        type(state, "ha ha", "ha hha ha", 0); // unrelated replacement drops rather than moves
        expect(describe(runs(state)), "ha hha ha/-");
        restore(state, "ha ha", "{\"stagEffects\":[[3,5,\"SHAKE\"]]}");
        runs(state);
        type(state, "ha ha", "ha ha ha", 3); // inserted before the range, among repeated words
        expect(describe(runs(state)), "ha ha /-", "ha/SHAKE");
        type(state, "ha ha ha", "ha ha hxa", 8); // edited inside the range
        expect(describe(runs(state)), "ha ha hxa/-");
    }

    private String selectAndChoose() throws Exception {
        AccessibilityServiceInfo info = getUiAutomation().getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        getUiAutomation().setServiceInfo(info);
        Intent launch = getTargetContext().getPackageManager().getLaunchIntentForPackage(getTargetContext().getPackageName());
        require(launch != null, "no launcher");
        Activity activity = startActivitySync(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Class<?> bar = loader.loadClass(COMPOSE + "MessageComposerBarKt");
        Class<?> function2 = loader.loadClass("kotlin.jvm.functions.Function2");
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> modifier = loader.loadClass("androidx.compose.ui.Modifier");
        Class<?> compose = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        Method field = null;
        for (Method method : bar.getDeclaredMethods())
            if (method.getName().equals("StyledMessageTextField-GHTll3U")) field = method;
        require(field != null, "no composer text field");
        field.setAccessible(true);
        Method text = field;
        Method wrap = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        AtomicReference<Throwable> problem = new AtomicReference<>();
        AtomicReference<View> surface = new AtomicReference<>();
        AtomicReference<Object> holder = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                Object state = newState();
                restore(state, "celebrate", null);
                holder.set(state);
                Object content = Proxy.newProxyInstance(loader, new Class<?>[]{function2}, (p, m, a) -> {
                    if (!m.getName().equals("invoke")) return m.getName().equals("equals") ? p == a[0]
                        : m.getName().equals("hashCode") ? System.identityHashCode(p) : "offline composer fixture";
                    try {
                        text.invoke(null, state, modifier.getField("Companion").get(null), "", null, 0f, false, null,
                            0f, a[0], 0, 0xF8);
                    } catch (Throwable error) { problem.compareAndSet(null, error); }
                    return unit;
                });
                View render = (View) compose.getConstructor(Context.class).newInstance(activity);
                compose.getMethod("setContent", function2).invoke(render, wrap.invoke(null, 54263108, true, content));
                FrameLayout safe = new FrameLayout(activity);
                safe.setBackgroundColor(Color.WHITE);
                float density = activity.getResources().getDisplayMetrics().density;
                FrameLayout.LayoutParams inner = new FrameLayout.LayoutParams(-1, Math.round(56 * density));
                inner.topMargin = Math.round(260 * density);
                safe.addView(render, inner);
                activity.addContentView(safe, new FrameLayout.LayoutParams(-1, -1));
                safe.bringToFront();
                surface.set(render);
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        SystemClock.sleep(1500);
        if (problem.get() != null) throw new AssertionError("Native composer failed to draw", problem.get());
        int[] origin = new int[2];
        float density = activity.getResources().getDisplayMetrics().density;
        runOnMainSync(() -> surface.get().getLocationOnScreen(origin));
        longPress(origin[0] + 40 * density, origin[1] + surface.get().getHeight() / 2f);
        SystemClock.sleep(1200);
        if (problem.get() != null) throw new AssertionError("Composer failed during selection", problem.get());
        AccessibilityNodeInfo item = find("Text Effects");
        if (item == null) {
            AccessibilityNodeInfo more = find("More options");
            require(more != null, "selection menu did not open: " + screen());
            tap(more);
            item = find("Text Effects");
        }
        require(item != null, "no Text Effects item: " + screen());
        tap(item);
        AccessibilityNodeInfo shake = find("Shake");
        require(shake != null && find("Jitter") != null, "effect dialog did not open: " + screen());
        String dialog = screen();
        tap(shake);
        AtomicReference<List<String>> chosen = new AtomicReference<>();
        runOnMainSync(() -> {
            try { chosen.set(describe(runs(holder.get()))); } catch (Throwable error) { problem.set(error); }
        });
        if (problem.get() != null) throw new AssertionError(problem.get());
        expect(chosen.get(), "celebrate/SHAKE");
        // Drop the selection highlight, which hides the tint that marks the affected words.
        runOnMainSync(() -> {
            try {
                Object input = stateClass.getMethod("getFieldState").invoke(holder.get());
                loader.loadClass("androidx.compose.foundation.text.input.TextFieldStateKt")
                    .getMethod("setTextAndPlaceCursorAtEnd", input.getClass(), String.class)
                    .invoke(null, input, "celebrate");
            } catch (Throwable error) { problem.set(error); }
        });
        SystemClock.sleep(3500);
        if (problem.get() != null) throw new AssertionError(problem.get());
        Bitmap marked = getUiAutomation().takeScreenshot();
        int tinted = 0;
        for (int y = origin[1]; y < origin[1] + surface.get().getHeight(); y += 2)
            for (int x = origin[0]; x < marked.getWidth(); x += 2) {
                int pixel = marked.getPixel(x, y);
                if (Color.blue(pixel) - Color.red(pixel) > 45 && Color.green(pixel) > 160) tinted++;
            }
        require(tinted > 100, "effect range was not tinted: " + tinted);
        return dialog + "," + screen();
    }

    private String screen() {
        Bitmap source = getUiAutomation().takeScreenshot();
        Bitmap small = Bitmap.createScaledBitmap(source, 360, source.getHeight() * 360 / source.getWidth(), true);
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.PNG, 100, image);
        return android.util.Base64.encodeToString(image.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private AccessibilityNodeInfo find(String label) {
        for (int attempt = 0; attempt < 10; attempt++) {
            for (AccessibilityWindowInfo window : getUiAutomation().getWindows()) {
                AccessibilityNodeInfo match = search(window.getRoot(), label);
                if (match != null) return match;
            }
            SystemClock.sleep(200);
        }
        return null;
    }

    private static AccessibilityNodeInfo search(AccessibilityNodeInfo node, String label) {
        if (node == null) return null;
        if (label.contentEquals(String.valueOf(node.getText()))
            || label.contentEquals(String.valueOf(node.getContentDescription()))) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo match = search(node.getChild(i), label);
            if (match != null) return match;
        }
        return null;
    }

    private void tap(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        press(bounds.exactCenterX(), bounds.exactCenterY(), 60);
        SystemClock.sleep(900);
    }

    private void longPress(float x, float y) { press(x, y, 900); }

    private void press(float x, float y, long millis) {
        long down = SystemClock.uptimeMillis();
        inject(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0));
        SystemClock.sleep(millis);
        inject(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
    }

    private void inject(MotionEvent event) {
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        getUiAutomation().injectInputEvent(event, true);
        event.recycle();
    }

    private static void require(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
