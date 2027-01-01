package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicReference;

/** Composes the real reply thread overlay over a synthetic thread and photographs the screen. */
public final class ThreadSmoke extends Instrumentation {
    private static final String APP = "com.localob.messaging.";
    private ClassLoader loader;
    private Bundle args;

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); args = arguments; start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            run(result);
            result.putString("OB_THREAD_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private Object value(Class<?> type) {
        if (type == boolean.class || type == Boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == String.class) return "";
        if (type == java.util.List.class) return new ArrayList<>();
        if (type == java.util.Set.class) return Collections.emptySet();
        if (type == java.util.Map.class) return new HashMap<>();
        if (type.getName().startsWith("kotlinx.coroutines.flow.") && type.getName().endsWith("StateFlow")) {
            try {
                return loader.loadClass("kotlinx.coroutines.flow.StateFlowKt")
                    .getMethod("MutableStateFlow", Object.class).invoke(null, new Object[]{null});
            } catch (Exception error) { throw new AssertionError(error); }
        }
        if (type.isInterface()) return stub(type);
        return null;
    }

    /** Answers every call on an interface with an empty value. */
    private Object stub(Class<?> type) {
        return Proxy.newProxyInstance(loader, new Class<?>[]{type}, (proxy, method, a) -> {
            if ("equals".equals(method.getName())) return proxy == a[0];
            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
            if ("toString".equals(method.getName())) return "stub " + type.getName();
            if ("invoke".equals(method.getName())) return loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
            return value(method.getReturnType());
        });
    }

    private Object set(Object target, String name, Class<?> type, Object value) throws Exception {
        target.getClass().getMethod(name, type).invoke(target, value);
        return target;
    }

    private void run(Bundle result) throws Exception {
        Context target = getTargetContext();
        Intent intent = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
        Activity activity = startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        loader = activity.getClassLoader();
        SystemClock.sleep(2000);
        Class<?> database = loader.loadClass(APP + "backend.db.Database");
        Object db = database.getField("INSTANCE").get(null);
        database.getMethod("initForTesting", java.io.File.class)
            .invoke(db, new java.io.File(target.getCacheDir(), "thread-overlay-" + SystemClock.elapsedRealtime()));
        Object chats = database.getMethod("getChats").invoke(db);
        Object messages = database.getMethod("getMessages").invoke(db);
        Object handles = database.getMethod("getHandles").invoke(db);
        Method put = chats.getClass().getMethod("put", Object.class);

        Object handle = loader.loadClass(APP + "backend.db.Handle").getConstructor().newInstance();
        set(handle, "setAddress", String.class, "+15550001111");
        set(handle, "setService", String.class, "iMessage");
        set(handle, "setUniqueAddressAndService", String.class, "+15550001111/iMessage");
        put.invoke(handles, handle);
        Class<?> chatClass = loader.loadClass(APP + "backend.db.Chat");
        Object chat = chatClass.getConstructor().newInstance();
        set(chat, "setGuid", String.class, "iMessage;-;+15550001111");
        set(chat, "setChatIdentifier", String.class, "+15550001111");
        put.invoke(chats, chat);
        Object members = chatClass.getMethod("getHandles").invoke(chat);
        members.getClass().getMethod("add", Object.class).invoke(members, handle);
        put.invoke(chats, chat);

        target.getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE).edit().putInt("receipt_mode", 1).commit();
        // "orphan": a merged conversation whose thread starter is not in this database.
        boolean orphan = "orphan".equals(args.getString("screen"));
        String root = orphan ? "7C000000-F40D-452E-B320-A96D33199800" : "9A500C88-F40D-452E-B320-A96D33199800";
        target.getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("receipt_sent_read:" + root, "menusent".equals(args.getString("screen"))).commit();
        Class<?> messageClass = loader.loadClass(APP + "backend.db.Message");
        String[] texts = {"Thread root message", "First reply in the thread", "Second reply in the thread"};
        // The orphan thread has more than stock's first page of 40, to cover the page size on that path.
        for (int i = orphan ? 1 : 0; i < (orphan ? 61 : texts.length); i++) {
            Object message = messageClass.getConstructor().newInstance();
            set(message, "setGuid", String.class, i == 0 ? root : root.substring(0, root.length() - 1) + i);
            set(message, "setText", String.class, i < texts.length ? texts[i] : "Reply " + i);
            set(message, "setDateCreated", Date.class, new Date(1735000000000L + i * 60000L));
            set(message, "setFromMe", Boolean.class, i == 1);
            if (i == 1 && "status".equals(args.getString("screen")))
                set(message, "setDateDelivered", Date.class, new Date(1735000000000L + 90000L));
            if (i > 0) set(message, "setThreadOriginatorGuid", String.class, root);
            Object relation = messageClass.getMethod("getChat").invoke(message);
            relation.getClass().getMethod("setTarget", Object.class).invoke(relation, chat);
            put.invoke(messages, message);
        }

        Object shown = chat;
        if (orphan) {
            Object routing = null, merged = null;
            for (java.lang.reflect.Constructor<?> c : loader.loadClass(APP + "backend.domain.MergedChat$Routing").getConstructors())
                if (c.getParameterTypes().length == 3) {
                    Class<?>[] p = c.getParameterTypes();
                    routing = c.newInstance(value(p[0]), value(p[1]), value(p[2]));
                }
            for (java.lang.reflect.Constructor<?> c : loader.loadClass(APP + "backend.domain.MergedChat").getConstructors())
                if (c.getParameterTypes().length == 2) merged = c.newInstance(Collections.singletonList(chat), routing);
            shown = merged;
        }

        Class<?> composeView = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> function2 = loader.loadClass("kotlin.jvm.functions.Function2");
        Class<?> view = loader.loadClass(APP + "app.messaging.ConversationViewScreenKt");
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        Method overlay = null;
        for (Method method : view.getDeclaredMethods()) if (method.getName().equals("ThreadOverlay")) overlay = method;
        overlay.setAccessible(true);
        Class<?>[] types = overlay.getParameterTypes();
        Object[] values = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            String name = types[i].getName();
            if (i == 0) values[i] = shown;
            else if (name.equals("java.lang.String")) values[i] = root;
            else if (name.equals("androidx.compose.ui.Modifier")) values[i] = types[i].getField("Companion").get(null);
            else if (name.equals("androidx.compose.runtime.Composer")) values[i] = null;
            else if (name.equals("kotlin.Pair")) values[i] = null;
            else values[i] = value(types[i]);
        }
        if (args.getString("screen", "").startsWith("menu")) {
            for (Method method : view.getDeclaredMethods()) if (method.getName().equals("ReactionOverlay")) overlay = method;
            overlay.setAccessible(true);
            types = overlay.getParameterTypes();
            values = new Object[types.length];
            Object pressed = ((java.util.List<?>) messages.getClass().getMethod("getAll").invoke(messages)).get(0);
            for (int i = 0; i < types.length; i++) {
                String name = types[i].getName();
                if (name.equals(APP + "app.messaging.ReactionTarget")) {
                    for (java.lang.reflect.Constructor<?> c : types[i].getConstructors())
                        if (c.getParameterTypes().length == 8)
                            values[i] = c.newInstance(pressed, 0, ((long) Float.floatToIntBits(48f) << 32) | Float.floatToIntBits(600f),
                                (400L << 32) | 120L,
                                false, new ArrayList<>(), false, null);
                } else if (name.equals(APP + "backend.domain.Chat")) values[i] = chat;
                else if (name.equals("androidx.compose.runtime.Composer")) values[i] = null;
                else values[i] = value(types[i]);
            }
        }
        boolean status = "status".equals(args.getString("screen"));
        if (status) {
            for (Method method : view.getDeclaredMethods()) if (method.getName().equals("DeliveryStatusText")) overlay = method;
            overlay.setAccessible(true);
            types = overlay.getParameterTypes();
            values = new Object[types.length];
            for (Object sent : (java.util.List<?>) messages.getClass().getMethod("getAll").invoke(messages))
                if (Boolean.TRUE.equals(sent.getClass().getMethod("isFromMe").invoke(sent))) values[0] = sent;
            // A freshly loaded message computes its delivery state before its dates are set.
            values[0].getClass().getMethod("setDateDelivered", Date.class).invoke(values[0], new Date(1735000000000L + 90000L));
            values[1] = false;
            values[3] = 0;
        }
        // "size" and "sizeretry": the label of an attachment that is not downloaded.
        boolean size = args.getString("screen", "").startsWith("size");
        if (size) {
            for (Method method : view.getDeclaredMethods()) if (method.getName().equals("AttachmentLabel")) overlay = method;
            overlay.setAccessible(true);
            types = overlay.getParameterTypes();
            values = new Object[types.length];
            for (int i = 1; i < types.length; i++)
                values[i] = types[i].getName().equals("androidx.compose.runtime.Composer") ? null : value(types[i]);
            Object attachment = loader.loadClass(APP + "backend.db.Attachment").getConstructor().newInstance();
            set(attachment, "setGuid", String.class, "size-fixture_0");
            set(attachment, "setTransferName", String.class, "clip.mp4");
            set(attachment, "setMimeType", String.class, "video/mp4");
            set(attachment, "setTotalBytes", Long.class, 4404019L);
            values[0] = attachment;
            values[2] = "sizeretry".equals(args.getString("screen"));
        }
        final Method call = overlay;
        final Class<?>[] parameters = types;
        final Object[] fixed = values;
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Class<?> contactsApi = loader.loadClass(APP + "app.messaging.AppContacts");
        Class<?> contactsKt = loader.loadClass(APP + "app.messaging.AppContactsKt");
        Class<?> local = loader.loadClass("androidx.compose.runtime.ProvidableCompositionLocal");
        Class<?> provided = loader.loadClass("androidx.compose.runtime.ProvidedValue");
        Class<?> localKt = loader.loadClass("androidx.compose.runtime.CompositionLocalKt");
        Object bookValue = local.getMethod("provides", Object.class)
            .invoke(contactsKt.getMethod("getLocalContacts").invoke(null), stub(contactsApi));
        Object locals = java.lang.reflect.Array.newInstance(provided, 1);
        java.lang.reflect.Array.set(locals, 0, bookValue);
        Method provider = localKt.getMethod("CompositionLocalProvider", locals.getClass(), function2, composer, int.class);
        Method wrap = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        Object body = Proxy.newProxyInstance(loader, new Class<?>[]{function2}, (proxy, method, a) -> {
            if (!"invoke".equals(method.getName())) return "equals".equals(method.getName()) ? (Object) (proxy == a[0])
                : "hashCode".equals(method.getName()) ? (Object) System.identityHashCode(proxy) : "overlay";
            Object[] passed = fixed.clone();
            for (int i = 0; i < parameters.length; i++) if (parameters[i] == composer) passed[i] = a[0];
            try { call.invoke(null, passed); }
            catch (Throwable error) { problem.compareAndSet(null, error); }
            return unit;
        });
        Object content = wrap.invoke(null, 85017601, true, body);
        Object rootBody = Proxy.newProxyInstance(loader, new Class<?>[]{function2}, (proxy, method, a) -> {
            if (!"invoke".equals(method.getName())) return "equals".equals(method.getName()) ? (Object) (proxy == a[0])
                : "hashCode".equals(method.getName()) ? (Object) System.identityHashCode(proxy) : "locals";
            try { provider.invoke(null, locals, content, a[0], 0); }
            catch (Throwable error) { problem.compareAndSet(null, error); }
            return unit;
        });
        Object screen = wrap.invoke(null, 85017602, true, rootBody);
        AtomicReference<View> rendered = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                FrameLayout surface = new FrameLayout(activity);
                surface.setBackgroundColor(Color.WHITE);
                if (status) surface.setPadding(20, 200, 20, 0);
                View render = (View) composeView.getConstructor(Context.class).newInstance(activity);
                composeView.getMethod("setContent", function2).invoke(render, screen);
                surface.addView(render, new FrameLayout.LayoutParams(-1, status ? -2 : -1));
                if (status) rendered.set(render);
                activity.addContentView(surface, new FrameLayout.LayoutParams(-1, -1));
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        SystemClock.sleep(6000);
        if (problem.get() != null) throw new AssertionError("overlay did not compose", problem.get());
        result.putString("OB_THREAD_LOG", shell("logcat -d -s THREAD_DEBUG:D").replace('\n', '|'));
        if (orphan && !result.getString("OB_THREAD_LOG").contains(root + " gathering: 60 message"))
            throw new AssertionError("thread without its starter did not open with all replies: " + result.getString("OB_THREAD_LOG"));
        Bitmap shot = getUiAutomation().takeScreenshot();
        Bitmap small = Bitmap.createScaledBitmap(shot, 360, shot.getHeight() * 360 / shot.getWidth(), true);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.PNG, 100, png);
        result.putString("OB_THREAD_PIXELS", android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP));
        if (size) {
            String line = ("sizeretry".equals(args.getString("screen")) ? "Tap to retry" : "Tap to download") + " \u00b7 4.2 MB";
            android.view.accessibility.AccessibilityNodeInfo node = find(line);
            for (int i = 0; node == null && i < 10; i++) { SystemClock.sleep(500); node = find(line); }
            StringBuilder seen = new StringBuilder();
            describe(getUiAutomation().getRootInActiveWindow(), seen);
            require(node != null, "no line " + line + "; screen has: " + seen);
        }
        if (status) {
            Object state = values[0] == null ? "no message" : ((Object) values[0]).getClass().getMethod("getDeliveryStateFlow").invoke(values[0]);
            if (values[0] != null) state = loader.loadClass("kotlinx.coroutines.flow.StateFlow").getMethod("getValue").invoke(state);
            android.util.Log.e("OB_STATUS", "state " + state + " size " + rendered.get().getWidth() + "x" + rendered.get().getHeight());
            result.putString("OB_STATUS", "state " + state + " size " + rendered.get().getWidth() + "x" + rendered.get().getHeight()
                + " log " + shell("logcat -d -t 400 AndroidRuntime:E Compose:V ComposeInternal:V System.err:W *:S").replace('\n', '|'));
            // Real touches on the status line itself: open the dates, then close them again.
            require(find("Sent: ") == null, "dates were open before any tap");
            tap("Delivered");
            require(find("Sent: ") != null && find("Delivered: ") != null, "tapping the status line showed no dates");
            tap("Sent: ");
            require(find("Sent: ") == null && find("Delivered") != null, "a second tap did not close the dates");
            tap("Delivered");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** Walks the tree: Compose does not answer findAccessibilityNodeInfosByText. */
    private android.view.accessibility.AccessibilityNodeInfo find(String text) {
        return find(getUiAutomation().getRootInActiveWindow(), text);
    }

    private static android.view.accessibility.AccessibilityNodeInfo find(
            android.view.accessibility.AccessibilityNodeInfo node, String text) {
        if (node == null) return null;
        if (node.getText() != null && node.getText().toString().contains(text)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            android.view.accessibility.AccessibilityNodeInfo found = find(node.getChild(i), text);
            if (found != null) return found;
        }
        return null;
    }

    private static void describe(android.view.accessibility.AccessibilityNodeInfo node, StringBuilder into) {
        if (node == null) return;
        if (node.getText() != null) into.append('[').append(node.getText()).append(']');
        if (node.getContentDescription() != null) into.append('(').append(node.getContentDescription()).append(')');
        for (int i = 0; i < node.getChildCount(); i++) describe(node.getChild(i), into);
    }

    private void tap(String text) throws Exception {
        android.view.accessibility.AccessibilityNodeInfo node = find(text);
        // Compose fills the accessibility tree only once something has asked for it.
        for (int i = 0; node == null && i < 10; i++) { SystemClock.sleep(500); node = find(text); }
        if (node == null) {
            StringBuilder seen = new StringBuilder();
            describe(getUiAutomation().getRootInActiveWindow(), seen);
            android.util.Log.e("OB_STATUS", "screen: " + seen);
            throw new AssertionError("nothing on screen says " + text + "; screen has: " + seen);
        }
        android.graphics.Rect bounds = new android.graphics.Rect();
        node.getBoundsInScreen(bounds);
        shell("input tap " + bounds.centerX() + " " + bounds.centerY());
        SystemClock.sleep(1500);
    }

    private String shell(String command) throws Exception {
        try (ParcelFileDescriptor pipe = getUiAutomation().executeShellCommand(command);
             InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pipe)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }
}
