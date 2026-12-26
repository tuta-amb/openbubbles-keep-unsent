package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inspector.WindowInspector;
import android.widget.Button;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Runs only on a fresh, offline CI emulator. Never shipped or used on user data. */
public final class PinSmoke extends Instrumentation {
    private String pixels;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        final Bundle result = new Bundle();
        try {
            testDialogAndDraft();
            result.putString("OB_PIN_PIXELS", pixels);
            result.putString("OB_PIN_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void testDialogAndDraft() throws Exception {
        final Context target = getTargetContext();
        Intent intent = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
        require(intent != null, "test target has no launcher");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = startActivitySync(intent);
        waitForIdleSync();

        ClassLoader loader = activity.getClassLoader();
        Class<?> stateClass = loader.loadClass("com.localob.messaging.app.messaging.composer.MessageComposerState");
        Class<?> pinClass = loader.loadClass("lol.stag.ob.runtime.ManualPin");
        Class<?> fn = loader.loadClass("kotlin.jvm.functions.Function0");
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        AtomicBoolean done = new AtomicBoolean(false);
        AtomicBoolean gps = new AtomicBoolean(false);
        Object onDone = callback(loader, fn, unit, done);
        Object useGps = callback(loader, fn, unit, gps);
        AtomicReference<Object> state = new AtomicReference<>();
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Runnable open = () -> {
            try {
                if (state.get() == null) state.set(stateClass.getConstructor().newInstance());
                Object call = pinClass.getMethod("wrap", Context.class, stateClass, fn, fn)
                    .invoke(null, activity, state.get(), onDone, useGps);
                fn.getMethod("invoke").invoke(call);
            } catch (Throwable error) { problem.set(error); }
        };

        runOnMainSync(open);
        if (problem.get() != null) throw new AssertionError("could not open real coordinate dialog", problem.get());
        require(awaitText("Choose a map pin") != null, "coordinate dialog title not found");
        setCoordinate(0, "91");
        setCoordinate(1, "-73.25");
        click("Attach pin");
        require(awaitText("Choose a map pin") != null, "invalid coordinate dismissed the dialog");
        require(!done.get() && !gps.get(), "invalid input called a draft or GPS callback");
        require(attachments(stateClass, state.get()).isEmpty(), "invalid input created a draft attachment");

        setCoordinate(0, "40.25");
        click("Attach pin");
        waitForIdleSync();
        require(done.get() && !gps.get(), "draft did not finish exactly on the manual path");
        List<?> drafts = attachments(stateClass, state.get());
        require(drafts.size() == 1, "expected exactly one attachment");
        Object draft = drafts.get(0);
        Method mime = draft.getClass().getMethod("getMimeType");
        require("text/x-vlocation".equals(mime.invoke(draft)), "wrong attachment MIME type");
        String path = (String) draft.getClass().getMethod("getLocalPath").invoke(draft);
        String vcf = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
        require(vcf.contains("BEGIN:VCARD") && vcf.contains("40.25") && vcf.contains("-73.25"),
            "the stock vCard writer did not preserve the entered coordinates");
        // Apple's own name for a current location. Anything added to it shows up in the iPhone's title.
        String suffix = ".loc.vcf";
        String name = (String) draft.getClass().getMethod("getFileName").invoke(draft);
        require(name.equals("CL" + suffix) && path.endsWith("/" + name), "blank title did not use Apple's name: " + name);
        Files.deleteIfExists(Paths.get(path));

        // The GPS path: verify the hooked writer loads, and what its file gets renamed to.
        loader.loadClass("com.localob.messaging.app.messaging.CurrentLocationKt$writeLocationVcf$2").getDeclaredMethods();
        java.io.File renamed = (java.io.File) pinClass.getMethod("currentLocationFile", java.io.File.class)
            .invoke(null, new java.io.File(target.getCacheDir(), "temp-0a1b2c3d-CL.loc.vcf"));
        require(renamed.getName().equals("CL.loc.vcf") && renamed.getParentFile().isDirectory(),
            "GPS send kept the temporary name: " + renamed);

        done.set(false);
        runOnMainSync(open);
        if (problem.get() != null) throw new AssertionError("could not open the titled pin dialog", problem.get());
        require(awaitText("Choose a map pin") != null, "titled pin dialog not found");
        setCoordinate(0, "40.25");
        setCoordinate(1, "-73.25");
        setCoordinate(2, "Cafe; 5/6, upstairs");
        SystemClock.sleep(700);
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        android.graphics.Bitmap shot = getUiAutomation().takeScreenshot();
        android.graphics.Bitmap.createScaledBitmap(shot, 360, shot.getHeight() * 360 / shot.getWidth(), true)
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
        pixels = android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
        click("Attach pin");
        waitForIdleSync();
        List<?> titled = attachments(stateClass, state.get());
        require(titled.size() == 2, "titled pin was not attached");
        Object pin = titled.get(1);
        String pinName = (String) pin.getClass().getMethod("getFileName").invoke(pin);
        require(pinName.equals("Cafe; 5-6, upstairs" + suffix), "title missing from the file name: " + pinName);
        String card = new String(Files.readAllBytes(Paths.get(
            (String) pin.getClass().getMethod("getLocalPath").invoke(pin))), StandardCharsets.UTF_8);
        require(card.contains("FN:Cafe\\; 5/6\\, upstairs") && card.contains("N:;Cafe\\; 5/6\\, upstairs;;;"),
            "title missing from the vCard");

        done.set(false);
        runOnMainSync(open);
        if (problem.get() != null) throw new AssertionError("could not reopen the coordinate dialog", problem.get());
        click("Use GPS");
        waitForIdleSync();
        require(gps.get() && !done.get(), "Use GPS did not take the separate stock callback");
        require(attachments(stateClass, state.get()).size() == 2, "GPS callback changed the manual drafts");
    }

    private static Object callback(ClassLoader loader, Class<?> type, Object unit, AtomicBoolean flag) {
        return Proxy.newProxyInstance(loader, new Class<?>[]{type}, (proxy, method, args) -> {
            if ("invoke".equals(method.getName())) { flag.set(true); return unit; }
            if ("toString".equals(method.getName())) return "offline test callback";
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("equals".equals(method.getName())) return proxy == args[0];
            throw new UnsupportedOperationException(method.getName());
        });
    }

    private static List<?> attachments(Class<?> type, Object state) throws Exception {
        return (List<?>) type.getMethod("getAttachments").invoke(state);
    }

    private void click(String label) {
        AtomicBoolean clicked = new AtomicBoolean(false);
        for (int attempt = 0; attempt < 20 && !clicked.get(); attempt++) {
            runOnMainSync(() -> {
                for (View window : WindowInspector.getGlobalWindowViews()) {
                    Button button = findButton(window, label);
                    if (button != null && button.performClick()) {
                        clicked.set(true);
                        return;
                    }
                }
            });
            if (!clicked.get()) SystemClock.sleep(150);
        }
        require(clicked.get(), "could not click " + label);
    }

    private static Button findButton(View view, String label) {
        if (view instanceof Button && view.isShown() && view.isEnabled()) {
            Button button = (Button) view;
            if (label.equalsIgnoreCase(button.getText().toString())) return button;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button result = findButton(group.getChildAt(i), label);
                if (result != null) return result;
            }
        }
        return null;
    }

    private AccessibilityNodeInfo awaitText(String value) {
        for (int attempt = 0; attempt < 30; attempt++) {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(value)) {
                    if (value.contentEquals(node.getText() == null ? "" : node.getText())) return node;
                }
            }
            SystemClock.sleep(150);
        }
        return null;
    }

    private void setCoordinate(int index, String text) {
        AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
        List<AccessibilityNodeInfo> edits = new ArrayList<>();
        findEdits(root, edits);
        edits.sort(Comparator.comparingInt(n -> { Rect r = new Rect(); n.getBoundsInScreen(r); return r.top; }));
        require(edits.size() == 3, "pin dialog did not expose both coordinates and the title");
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        require(edits.get(index).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args), "could not enter a coordinate");
    }

    private static void findEdits(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out) {
        if (node == null) return;
        if (node.isEditable() && "android.widget.EditText".contentEquals(node.getClassName())) out.add(node);
        for (int i = 0; i < node.getChildCount(); i++) findEdits(node.getChild(i), out);
    }

    private static void require(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
}
