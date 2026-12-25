package lol.stag.ob.runtime;

import androidx.compose.foundation.lazy.grid.LazyGridState;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.CompositionLocalKt;
import androidx.compose.runtime.ProvidedValue;
import androidx.compose.ui.platform.CompositionLocalsKt;
import androidx.compose.ui.unit.Density;
import androidx.compose.ui.unit.DensityKt;
import androidx.compose.runtime.MutableState;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.runtime.internal.ComposableLambdaKt;
import com.localob.messaging.app.messaging.EmojiCategory;
import com.localob.messaging.app.messaging.EmojiPickerKt;
import com.localob.messaging.app.messaging.PickerEmoji;
import com.localob.messaging.app.messaging.PickerSection;
import java.text.Normalizer;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function2;

public final class EmojiSearch {
    // Picker state stays local to a live grid. Tapbacks and stickers never share query text.
    private static final Map<LazyGridState, MutableState<String>> queries = new WeakHashMap<>();
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_WORD = Pattern.compile("[^a-z0-9]+");
    private static final Function2<Composer, Integer, Unit> label =
        ComposableLambdaKt.composableLambdaInstance(1726636102, false,
            (Function2<Composer, Integer, Unit>) (composer, flags) -> {
                EmojiPickerKt.stagEmojiSearchLabel("Search emoji", composer);
                return Unit.INSTANCE;
            });
    // The grid of the picker being composed. Set right before each call below, on the composing thread.
    private static LazyGridState bound;
    private static final float FIELD_SCALE = 0.8f;
    private EmojiSearch() {}

    public static void bind(LazyGridState grid) { bound = grid; }

    private static final class Index {
        static final Map<String, String> WORDS = new HashMap<>();
        static {
            for (String chunk : EmojiNames.DATA) for (String line : chunk.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) WORDS.put(key(line.substring(0, tab)), words(line.substring(tab + 1)));
            }
        }
    }

    private static MutableState<String> query(LazyGridState grid) {
        MutableState<String> state = queries.get(grid);
        if (state == null) {
            state = SnapshotStateKt.mutableStateOf("", SnapshotStateKt.<String>structuralEqualityPolicy());
            queries.put(grid, state);
        }
        return state;
    }

    private static String key(String glyph) { return glyph.replace("\uFE0F", "").replace("\uFE0E", ""); }

    private static String words(String text) {
        String folded = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("");
        return NON_WORD.matcher(folded.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static boolean matches(String emoji, String literal, String[] terms) {
        String glyph = key(emoji);
        if (glyph.equals(literal)) return true;
        if (terms.length == 0) return false;
        String name = Index.WORDS.get(glyph);
        if (name == null) return false;
        String[] tokens = name.split(" ");
        for (String term : terms) {
            boolean found = false;
            for (String token : tokens) if (token.startsWith(term)) { found = true; break; }
            if (!found) return false;
        }
        return true;
    }

    static Map<EmojiCategory, List<PickerEmoji>> filtered(Map<EmojiCategory, List<PickerEmoji>> stock,
                                                            String query) {
        if (stock == null) return null;
        String literal = key(query.trim());
        if (literal.isEmpty()) return stock;
        String ascii = words(literal);
        // When input is a glyph, match the exact glyph instead of its words.
        String[] terms = ascii.isEmpty() ? new String[0] : ascii.split(" ");
        Map<EmojiCategory, List<PickerEmoji>> result = new LinkedHashMap<>();
        for (Map.Entry<EmojiCategory, List<PickerEmoji>> section : stock.entrySet()) {
            List<PickerEmoji> matched = new ArrayList<>();
            for (PickerEmoji entry : section.getValue()) {
                boolean match = matches(entry.getEmoji(), literal, terms);
                if (!match) for (String variant : entry.getVariants()) {
                    if (matches(variant, literal, terms)) { match = true; break; }
                }
                if (match) matched.add(entry);
            }
            if (!matched.isEmpty()) result.put(section.getKey(), matched);
        }
        return result;
    }

    public static Map<EmojiCategory, List<PickerEmoji>> tapbacks(Map<EmojiCategory, List<PickerEmoji>> stock) {
        return filtered(stock, query(bound).getValue());
    }

    public static Map<EmojiCategory, List<PickerEmoji>> stickers(Map<EmojiCategory, List<PickerEmoji>> stock) {
        return filtered(stock, query(bound).getValue());
    }

    private static final class SearchSections extends AbstractList<PickerSection> {
        final List<PickerSection> visible;
        SearchSections(List<PickerSection> visible) { this.visible = visible; }
        @Override public PickerSection get(int index) { return visible.get(index); }
        @Override public int size() { return visible.size(); }
    }

    public static List<PickerSection> sections(List<PickerSection> stock) {
        if (query(bound).getValue().trim().isEmpty()) return new SearchSections(stock);
        List<PickerSection> visible = new ArrayList<>(stock.size());
        for (PickerSection item : stock) {
            String title = item.getTitle();
            if (!"Recently Used".equals(title) && !"Stickers".equals(title)) visible.add(item);
        }
        return new SearchSections(visible);
    }

    public static void row(List<PickerSection> sections, LazyGridState grid, Composer composer) {
        composer.startReplaceGroup(1726636101);
        if (sections instanceof SearchSections) render(query(grid), grid, sections.isEmpty(), composer);
        composer.endReplaceGroup();
    }

    private static void render(MutableState<String> query, LazyGridState grid, boolean empty, Composer composer) {
        String value = query.getValue();
        Function1<String, Unit> edit = edited -> {
            if (!value.equals(edited)) {
                query.setValue(edited);
                grid.requestScrollToItem(0, 0);
            }
            return Unit.INSTANCE;
        };
        // The stock Material field is 56dp tall with 16sp text. Scale its density down so height,
        // padding and text shrink together.
        Density density = composer.consume(CompositionLocalsKt.getLocalDensity());
        CompositionLocalKt.CompositionLocalProvider(new ProvidedValue<?>[] { CompositionLocalsKt.getLocalDensity()
                .provides(DensityKt.Density(density.getDensity() * FIELD_SCALE, density.getFontScale())) },
            (Function2<Composer, Integer, Unit>) (inner, flags) -> {
                EmojiPickerKt.stagEmojiSearchField(value, edit, label, inner);
                return Unit.INSTANCE;
            }, composer, 0);
        composer.startReplaceGroup(1726636103);
        if (empty && !value.trim().isEmpty()) EmojiPickerKt.stagEmojiSearchLabel("No matching emoji", composer);
        composer.endReplaceGroup();
    }
}
