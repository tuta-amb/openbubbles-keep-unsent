package lol.stag.ob.runtime;

import com.localob.messaging.app.messaging.EmojiCatalog_androidKt;
import com.localob.messaging.app.messaging.EmojiCategory;
import com.localob.messaging.app.messaging.PickerEmoji;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RegionalTapbacks {
    private static final int FIRST = 0x1F1E6;
    private static final int COUNT = 26;
    private RegionalTapbacks() {}

    // Copy only the reaction picker's Flags section. Don't mutate the shared (sticker) catalog.
    public static List<PickerEmoji> forSection(List<PickerEmoji> stock, EmojiCategory category) {
        if (category != EmojiCategory.FLAGS) return stock;
        boolean[] present = new boolean[COUNT];
        for (PickerEmoji entry : stock) {
            int letter = letterIndex(entry.getEmoji());
            if (letter >= 0) present[letter] = true;
        }
        List<PickerEmoji> result = new ArrayList<>(stock.size() + COUNT);
        for (int index = 0; index < COUNT; index++) {
            if (!present[index]) {
                String emoji = new String(Character.toChars(FIRST + index));
                result.add(new PickerEmoji(emoji, Collections.emptyList()));
            }
        }
        result.addAll(stock);
        return result;
    }

    // Display fallback only. Tap selection always receives the original regional indicator.
    public static String pickerGlyph(String emoji) {
        int letter = letterIndex(emoji);
        if (letter < 0 || EmojiCatalog_androidKt.canDrawEmoji(emoji)) return emoji;
        return String.valueOf((char) ('A' + letter));
    }

    private static int letterIndex(String text) {
        if (text == null || text.length() != 2) return -1;
        int index = text.codePointAt(0) - FIRST;
        return index >= 0 && index < COUNT ? index : -1;
    }
}
