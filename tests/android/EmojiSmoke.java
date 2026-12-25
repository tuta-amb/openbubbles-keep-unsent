package lol.stag.ob.smoke;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** Offline proof of catalog filtering, the stock mapper/UTF-8 writer and native picker rendering. */
public final class EmojiSmoke extends Instrumentation {
    private static final String APP = "com.localob.messaging.";
    private static final String PICKER = APP + "app.messaging.";
    private static final String RUST = APP + "backend.rust.";
    private static final String L = new String(Character.toChars(0x1F1F1));
    private static final String FLAG = new String(Character.toChars(0x1F1FA)) + new String(Character.toChars(0x1F1F8));
    private static final String JOY = new String(Character.toChars(0x1F602));
    private static final String FIRE = new String(Character.toChars(0x1F525));

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            ClassLoader loader = getTargetContext().getClassLoader();
            Map<Object, List<Object>> stock = syntheticCatalog(loader);
            verifyPatchedClasses(loader);
            checkSearch(loader, stock);
            for (int i = 0; i < 26; i++) roundTrip(loader, new String(Character.toChars(0x1F1E6 + i)));
            roundTrip(loader, FLAG);
            roundTrip(loader, JOY);
            result.putString("OB_EMOJI_PIXELS", render(loader, stock));
            result.putString("OB_EMOJI_OK", "true");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    // ART only verifies a class when it is initialized, so a bad patch can hide until the user opens
    // that screen. Initialize every class any patch edits.
    private static void verifyPatchedClasses(ClassLoader loader) throws Exception {
        for (String name : new String[]{
                "app.LocalObApplication", "app.settings.SettingsScreenKt", "app.messaging.ChatSettingsScreenKt",
                "app.messaging.ConversationViewScreenKt", "app.messaging.EmojiPickerKt",
                "app.messaging.composer.AttachmentPickerOverlay_androidKt", "app.messaging.composer.EmojiStickersKt",
                "backend.rustpush.ReceiptSender", "backend.db.Chat", "backend.domain.MergedChat"}) {
            Class.forName(APP + name, true, loader);
        }
    }

    private static Map<Object, List<Object>> syntheticCatalog(ClassLoader loader) throws Exception {
        Class<?> category = loader.loadClass(PICKER + "EmojiCategory");
        Class<?> item = loader.loadClass(PICKER + "PickerEmoji");
        java.lang.reflect.Constructor<?> make = item.getConstructor(String.class, List.class);
        Map<Object, List<Object>> stock = new LinkedHashMap<>();
        Object flags = category.getField("FLAGS").get(null);
        Object regular = null;
        for (Object candidate : category.getEnumConstants()) if (candidate != flags) { regular = candidate; break; }
        require(regular != null, "no regular emoji category");
        stock.put(regular, Arrays.asList(make.newInstance(JOY, Collections.emptyList()),
            make.newInstance(FIRE, Collections.emptyList())));
        stock.put(flags, Collections.singletonList(make.newInstance(FLAG, Collections.emptyList())));
        return stock;
    }

    private static void checkSearch(ClassLoader loader, Map<Object, List<Object>> stock) throws Exception {
        Method filter = loader.loadClass("lol.stag.ob.runtime.EmojiSearch")
            .getDeclaredMethod("filtered", Map.class, String.class, boolean.class);
        filter.setAccessible(true);
        List<String> letters = glyphs(filter.invoke(null, stock, "regional indicator", true));
        require(letters.size() == 26 && L.equals(letters.get(11)), "Tapback flags did not contain A–Z in order");
        require(glyphs(filter.invoke(null, stock, L, true)).equals(Collections.singletonList(L)), "L glyph search failed");
        require(glyphs(filter.invoke(null, stock, L, false)).isEmpty(), "Tapback letters leaked into sticker emoji");
        for (boolean tapback : new boolean[]{true, false}) {
            require(glyphs(filter.invoke(null, stock, "tears joy", tapback)).equals(Collections.singletonList(JOY)),
                "CLDR multi-keyword query failed");
            require(glyphs(filter.invoke(null, stock, FIRE, tapback)).equals(Collections.singletonList(FIRE)),
                "exact glyph query failed");
            require(glyphs(filter.invoke(null, stock, "xyzzy", tapback)).isEmpty(), "nonsense query had results");
        }
        List<String> complete = glyphs(filter.invoke(null, stock, "", true));
        require(complete.size() == 29 && FLAG.equals(complete.get(28)), "stock flags or standard emoji changed");
        require(glyphs(stock).equals(Arrays.asList(JOY, FIRE, FLAG)), "shared catalog mutated");
    }

    private static List<String> glyphs(Object result) throws Exception {
        List<String> values = new ArrayList<>();
        for (Object group : ((Map<?, ?>) result).values()) for (Object emoji : (List<?>) group) {
            values.add((String) emoji.getClass().getMethod("getEmoji").invoke(emoji));
        }
        return values;
    }

    private static void roundTrip(ClassLoader loader, String value) throws Exception {
        Class<?> kind = loader.loadClass(APP + "backend.domain.ReactionKind");
        Class<?> emoji = loader.loadClass(kind.getName() + "$Emoji");
        Class<?> mapper = loader.loadClass(APP + "backend.rustpush.OutgoingContentMapper");
        Object mapperInstance = mapper.getField("INSTANCE").get(null);
        Method convert = mapper.getDeclaredMethod("toRust", kind);
        convert.setAccessible(true);
        Object mapped = convert.invoke(mapperInstance, emoji.getConstructor(String.class).newInstance(value));
        Class<?> reaction = loader.loadClass(RUST + "Reaction");
        require(mapped.getClass().getName().equals(reaction.getName() + "$Emoji"), "wrong native reaction kind");
        Class<?> codec = loader.loadClass(RUST + "FfiConverterTypeReaction");
        Object converter = codec.getField("INSTANCE").get(null);
        ByteBuffer bytes = ByteBuffer.allocate(128);
        codec.getMethod("write-wUAv7VE", reaction, ByteBuffer.class).invoke(converter, mapped, bytes);
        bytes.flip();
        ByteBuffer payload = bytes.duplicate();
        int ignoredTag = payload.getInt();
        byte[] expected = value.getBytes(StandardCharsets.UTF_8);
        require(payload.getInt() == expected.length && payload.remaining() == expected.length,
            "unexpected payload length (variant " + ignoredTag + ")");
        byte[] actual = new byte[expected.length];
        payload.get(actual);
        require(Arrays.equals(actual, expected), "UTF-8 did not survive native bridge serialization");
        Object restored = codec.getMethod("read-GLPrAM8", ByteBuffer.class).invoke(converter, bytes);
        require(value.equals(restored.getClass().getMethod("getV1").invoke(restored)), "round trip lost the original emoji");
    }

    private String render(ClassLoader loader, Map<Object, List<Object>> stock) throws Exception {
        Intent launch = getTargetContext().getPackageManager().getLaunchIntentForPackage(getTargetContext().getPackageName());
        require(launch != null, "no launcher");
        Activity activity = startActivitySync(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Class<?> picker = loader.loadClass(PICKER + "EmojiPickerKt");
        Class<?> pickerEmoji = loader.loadClass(PICKER + "PickerEmoji");
        Class<?> function2 = loader.loadClass("kotlin.jvm.functions.Function2");
        Class<?> function3 = loader.loadClass("kotlin.jvm.functions.Function3");
        Class<?> composer = loader.loadClass("androidx.compose.runtime.Composer");
        Class<?> modifier = loader.loadClass("androidx.compose.ui.Modifier");
        Class<?> compose = loader.loadClass("androidx.compose.ui.platform.ComposeView");
        Class<?> gridClass = loader.loadClass("androidx.compose.foundation.lazy.grid.LazyGridState");
        Class<?> cells = loader.loadClass("androidx.compose.foundation.lazy.grid.GridCells");
        Class<?> drawable = loader.loadClass("org.jetbrains.compose.resources.DrawableResource");
        Class<?> search = loader.loadClass("lol.stag.ob.runtime.EmojiSearch");
        Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        Object fixed = loader.loadClass(cells.getName() + "$Fixed").getConstructor(int.class).newInstance(7);
        Method grid = picker.getDeclaredMethod("PickerGrid", List.class, gridClass, cells, function2, composer, int.class);
        grid.setAccessible(true);
        Method section = picker.getDeclaredMethod("emojiSection", String.class, drawable, List.class, function3);
        section.setAccessible(true);
        Method glyph = picker.getDeclaredMethod("EmojiGlyph", String.class, boolean.class, modifier, composer, int.class);
        glyph.setAccessible(true);
        Method wrap = loader.loadClass("androidx.compose.runtime.internal.ComposableLambdaKt")
            .getMethod("composableLambdaInstance", int.class, boolean.class, Object.class);
        Method chooser = search.getDeclaredMethod("query", gridClass);
        chooser.setAccessible(true);
        Method change = loader.loadClass("androidx.compose.runtime.MutableState").getMethod("setValue", Object.class);
        Method bind = search.getMethod("bind", gridClass);
        Method apply = search.getMethod("tapbacks", Map.class);
        Method sections = search.getMethod("sections", List.class);
        Method getEmoji = pickerEmoji.getMethod("getEmoji");
        Object companion = modifier.getField("Companion").get(null);
        Object flags = loader.loadClass(PICKER + "EmojiCategory").getField("FLAGS").get(null);
        Object icon = flags.getClass().getMethod("getIcon").invoke(flags);
        AtomicReference<Throwable> problem = new AtomicReference<>();
        AtomicReference<View> surface = new AtomicReference<>();
        Object cell = Proxy.newProxyInstance(loader, new Class<?>[]{function3}, (p, m, a) -> {
            if (!m.getName().equals("invoke")) return objectMethod(p, m.getName(), a);
            try { glyph.invoke(null, getEmoji.invoke(a[0]), false, companion, a[1], 0); }
            catch (Throwable error) { problem.compareAndSet(null, error); }
            return unit;
        });
        runOnMainSync(() -> {
            try {
                Object state = gridClass.getConstructor(int.class, int.class).newInstance(0, 0);
                change.invoke(chooser.invoke(null, state), "regional indicator");
                Object content = Proxy.newProxyInstance(loader, new Class<?>[]{function2}, (p, m, a) -> {
                    if (!m.getName().equals("invoke")) return objectMethod(p, m.getName(), a);
                    try {
                        bind.invoke(null, state);
                        List<?> matches = (List<?>) ((Map<?, ?>) apply.invoke(null, stock)).get(flags);
                        Object entry = section.invoke(null, "Flags", icon, matches, cell);
                        Object rows = sections.invoke(null, Collections.singletonList(entry));
                        grid.invoke(null, rows, state, fixed, null, a[0], 0);
                    } catch (Throwable error) { problem.compareAndSet(null, error); }
                    return unit;
                });
                View render = (View) compose.getConstructor(Context.class).newInstance(activity);
                compose.getMethod("setContent", function2).invoke(render, wrap.invoke(null, 54263107, true, content));
                FrameLayout safe = new FrameLayout(activity);
                safe.setBackgroundColor(Color.WHITE);
                int px = Math.round(330 * activity.getResources().getDisplayMetrics().density);
                safe.addView(render, new FrameLayout.LayoutParams(-1, px));
                activity.addContentView(safe, new FrameLayout.LayoutParams(-1, px));
                safe.bringToFront();
                surface.set(safe);
            } catch (Throwable error) { problem.compareAndSet(null, error); }
        });
        SystemClock.sleep(1800);
        if (problem.get() != null) throw new AssertionError("Native emoji search grid failed to draw", problem.get());
        AtomicReference<Bitmap> screenshot = new AtomicReference<>();
        runOnMainSync(() -> {
            View view = surface.get();
            if (view == null || !view.isShown() || view.getWidth() == 0 || view.getHeight() == 0) return;
            Bitmap rendered = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(rendered));
            screenshot.set(rendered);
        });
        Bitmap source = screenshot.get();
        require(source != null, "native emoji grid did not lay out");
        int ink = 0;
        for (int y = 0; y < source.getHeight(); y += 4) for (int x = 0; x < source.getWidth(); x += 4)
            if (source.getPixel(x, y) != Color.WHITE) ink++;
        require(ink > 40, "emoji grid rendered blank");
        int width = Math.min(640, source.getWidth());
        Bitmap display = Bitmap.createScaledBitmap(source, width, source.getHeight() * width / source.getWidth(), true);
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        display.compress(Bitmap.CompressFormat.PNG, 100, image);
        if (display != source) display.recycle();
        source.recycle();
        return android.util.Base64.encodeToString(image.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private static Object objectMethod(Object proxy, String name, Object[] args) {
        if ("equals".equals(name)) return proxy == args[0];
        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
        if ("toString".equals(name)) return "offline emoji picker fixture";
        throw new UnsupportedOperationException(name);
    }

    private static void require(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }
}
