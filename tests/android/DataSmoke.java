package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Date;

/** Checks loaded patch methods and synthetic records, with no credentials or network send. */
public final class DataSmoke extends Instrumentation {
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            ClassLoader loader = getTargetContext().getClassLoader();
            checkDates(loader);
            checkCutoff(loader);
            checkThreadPage(loader, getTargetContext().getCacheDir());
            result.putString("OB_ICON_PIXELS", checkIcon(getTargetContext()));
            result.putString("OB_DATA_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void checkDates(ClassLoader loader) throws Exception {
        Class<?> record = loader.loadClass("com.localob.messaging.backend.db.Message");
        Class<?> message = loader.loadClass("com.localob.messaging.backend.domain.Message");
        Class<?> formatter = loader.loadClass("lol.stag.ob.runtime.MessageDates");
        Object row = record.getConstructor().newInstance();
        record.getMethod("setDateCreated", Date.class).invoke(row, new Date(1735000000000L));
        record.getMethod("setDateDelivered", Date.class).invoke(row, new Date(1735000060000L));
        record.getMethod("setDateRead", Date.class).invoke(row, new Date(1735000120000L));
        Method outgoing = formatter.getMethod("outgoing", message, boolean.class, String.class);
        Method incoming = formatter.getMethod("incoming", message, String.class);
        String details = (String) outgoing.invoke(null, row, true, "Read");
        require(details.matches("Sent: [^\\n]+\\nDelivered: [^\\n]+\\nRead: [^\\n]+"), "incorrect outgoing date rows");
        require("Read".equals(outgoing.invoke(null, row, false, "Read")), "changed collapsed receipt status");
        record.getMethod("setDateDelivered", Date.class).invoke(row, new Object[]{null});
        details = (String) outgoing.invoke(null, row, true, "Read");
        require(details.matches("Sent: [^\\n]+\\nRead: [^\\n]+"), "invented missing delivery time");
        require(((String) incoming.invoke(null, row, "Received")).matches("Sent: [^\\n]+"), "invented local arrival/read time");
    }

    private static void checkCutoff(ClassLoader loader) throws Exception {
        Class<?> chat = loader.loadClass("com.localob.messaging.backend.db.Chat");
        Class<?> helper = loader.loadClass("lol.stag.ob.runtime.ManualReceipt");
        Class<?> target = loader.loadClass("lol.stag.ob.runtime.ManualReceipt$Target");
        Object requestedChat = chat.getConstructor().newInstance();
        Object otherChat = chat.getConstructor().newInstance();
        String olderGuid = "9A500C88-F40D-452E-B320-A96D331998A7";
        Method lookup = helper.getMethod("receiptGuid", chat);
        Constructor<?> constructor = target.getDeclaredConstructor(chat, String.class);
        constructor.setAccessible(true);
        Field holder = helper.getDeclaredField("manualTarget");
        holder.setAccessible(true);
        @SuppressWarnings("unchecked") ThreadLocal<Object> selection = (ThreadLocal<Object>) holder.get(null);
        require(lookup.invoke(null, requestedChat) == null, "unexpected baseline cutoff");
        selection.set(constructor.newInstance(requestedChat, olderGuid));
        try {
            require(olderGuid.equals(lookup.invoke(null, requestedChat)), "selected GUID was not used");
            require(lookup.invoke(null, otherChat) == null, "receipt cutoff leaked to another chat");
        } finally {
            selection.remove();
        }
        require(lookup.invoke(null, requestedChat) == null, "receipt cutoff was not cleared");
    }

    /** Loads the patched thread query and reads the page size out of the flow it builds. */
    private static void checkThreadPage(ClassLoader loader, java.io.File cache) throws Exception {
        // Instrumentation runs without the app's database, so open an empty throwaway one.
        Class<?> database = loader.loadClass("com.localob.messaging.backend.db.Database");
        database.getMethod("initForTesting", java.io.File.class)
            .invoke(database.getField("INSTANCE").get(null), new java.io.File(cache, "thread-page-test"));
        Class<?> chat = Class.forName("com.localob.messaging.backend.db.Chat", true, loader);
        Object flow = chat.getMethod("threadMessages", String.class, java.util.List.class)
            .invoke(chat.getConstructor().newInstance(), "offline-thread", new java.util.ArrayList<>());
        Object config = find(flow, "androidx.paging.PagingConfig", 6);
        require(config != null, "thread paging config not found");
        Field initial = config.getClass().getField("initialLoadSize");
        require(initial.getInt(config) == 250, "thread first page is " + initial.getInt(config));
    }

    private static Object find(Object value, String type, int depth) throws Exception {
        if (value == null || depth < 0) return null;
        if (value.getClass().getName().equals(type)) return value;
        for (Class<?> c = value.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.getType().isPrimitive() || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object found = find(field.get(value), type, depth - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Draws the installed launcher icon and checks the colour behind the glyph. */
    private static String checkIcon(android.content.Context context) throws Exception {
        android.graphics.drawable.Drawable icon =
            context.getPackageManager().getApplicationIcon(context.getPackageName());
        android.graphics.Bitmap bitmap =
            android.graphics.Bitmap.createBitmap(432, 432, android.graphics.Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 432, 432);
        icon.draw(new android.graphics.Canvas(bitmap));
        int behind = bitmap.getPixel(216, 60);
        require(behind == 0xff8b5cd6, "launcher icon colour " + Integer.toHexString(behind));
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
        return android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private static void require(boolean okay, String reason) {
        if (!okay) throw new AssertionError(reason);
    }
}
