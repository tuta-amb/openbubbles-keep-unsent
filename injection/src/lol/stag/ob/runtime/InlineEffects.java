package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.icu.text.BreakIterator;
import android.widget.Toast;
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope;
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope_androidKt;
import androidx.compose.foundation.text.input.TextFieldBuffer;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.MutableState;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import androidx.compose.ui.text.SpanStyle;
import com.localob.messaging.app.messaging.composer.MessageComposerState;
import com.localob.messaging.backend.domain.ComposerDraft;
import com.localob.messaging.backend.domain.ContentRun;
import com.localob.messaging.backend.domain.RunFormat;
import com.localob.messaging.backend.domain.TextEffectKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Inline text effects for ranges of the composer. The stock composer can only hold bold/italic flags,
 * so effect ranges live beside it and are applied to the stock content runs when they are built.
 */
public final class InlineEffects {
    private static final String KEY = "stagEffects";
    private static final WeakHashMap<MessageComposerState, Draft> drafts = new WeakHashMap<>();
    private static final MutableState<Integer> revision = SnapshotStateKt.mutableStateOf(0,
        SnapshotStateKt.<Integer>structuralEqualityPolicy());
    private static MessageComposerState annotating;

    private InlineEffects() {}

    private static final class Span {
        final int start, end;
        final TextEffectKind kind;

        Span(int start, int end, TextEffectKind kind) {
            this.start = start;
            this.end = end;
            this.kind = kind;
        }
    }

    private static final class Draft {
        // Null while a restored or edited message is waiting for the stock composer to set its text.
        String text;
        int expected;
        List<Span> spans = new ArrayList<>();
    }

    private static void changed() { revision.setValue(revision.getValue() + 1); }

    /** Keeps only effects whose characters were not touched by the change. */
    private static void move(Draft draft, String next, int cursor) {
        String old = draft.text;
        if (old.equals(next)) return;
        int limit = Math.min(old.length(), next.length()), head = 0, tail = 0;
        while (head < limit && old.charAt(head) == next.charAt(head)) head++;
        while (tail < limit - head && old.charAt(old.length() - 1 - tail) == next.charAt(next.length() - 1 - tail)) tail++;
        int delta = next.length() - old.length();
        // Repeated characters make a diff ambiguous. The cursor says where the edit really happened.
        if (delta > 0 && cursor >= delta && cursor <= next.length()
            && old.equals(next.substring(0, cursor - delta) + next.substring(cursor))) {
            head = cursor - delta;
            tail = old.length() - head;
        } else if (delta < 0 && cursor >= 0 && cursor - delta <= old.length()
            && next.equals(old.substring(0, cursor) + old.substring(cursor - delta))) {
            head = cursor;
            tail = next.length() - head;
        }
        List<Span> kept = new ArrayList<>();
        for (Span span : draft.spans) {
            if (span.end <= head) kept.add(span);
            else if (span.start >= old.length() - tail) kept.add(new Span(span.start + delta, span.end + delta, span.kind));
        }
        draft.spans = kept;
        draft.text = next;
    }

    private static Draft current(MessageComposerState state) {
        Draft draft = drafts.get(state);
        if (draft == null) return null;
        String text = state.getText();
        if (draft.text == null) {
            if (text.length() != draft.expected) return null;
            draft.text = text;
        } else move(draft, text, -1);
        return draft;
    }

    private static void load(MessageComposerState state, List<Span> spans, int length) {
        if (spans.isEmpty()) drafts.remove(state);
        else {
            Draft draft = new Draft();
            draft.spans = spans;
            draft.expected = length;
            drafts.put(state, draft);
        }
        changed();
    }

    public static void edited(MessageComposerState state, CharSequence before, CharSequence after, long selection) {
        Draft draft = drafts.get(state);
        if (draft == null) return;
        if (draft.text == null) draft.text = before.toString();
        else move(draft, before.toString(), -1);
        int start = (int) (selection >>> 32), end = (int) selection;
        move(draft, after.toString(), start == end ? end : -1);
    }

    public static void cleared(MessageComposerState state) {
        if (drafts.remove(state) != null) changed();
    }

    static void apply(MessageComposerState state, int start, int end, TextEffectKind kind) {
        String text = state.getText();
        Draft draft = current(state);
        if (draft == null) {
            draft = new Draft();
            draft.text = text;
            drafts.put(state, draft);
        }
        BreakIterator letters = BreakIterator.getCharacterInstance(Locale.ROOT);
        letters.setText(text);
        while (start > 0 && !letters.isBoundary(start)) start--;
        while (end < text.length() && !letters.isBoundary(end)) end++;
        List<Span> next = new ArrayList<>();
        for (Span span : draft.spans) {
            if (span.start < start) next.add(new Span(span.start, Math.min(span.end, start), span.kind));
            if (span.end > end) next.add(new Span(Math.max(span.start, end), span.end, span.kind));
        }
        if (kind != null) next.add(new Span(start, end, kind));
        next.sort((a, b) -> a.start - b.start);
        draft.spans = next;
        changed();
    }

    private static String label(TextEffectKind kind) {
        String name = kind.name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private static void choose(MessageComposerState state, Context context, String text, int start, int end) {
        TextEffectKind[] kinds = TextEffectKind.values();
        String[] names = new String[kinds.length + 1];
        for (int i = 0; i < kinds.length; i++) names[i] = label(kinds[i]);
        names[kinds.length] = "No effect";
        new AlertDialog.Builder(context).setTitle("Text Effects").setItems(names, (dialog, which) -> {
            // The draft can change under an open dialog. Never move an effect onto different words.
            if (!text.equals(state.getText())) {
                Toast.makeText(context, "The text changed. Select it again.", Toast.LENGTH_SHORT).show();
                return;
            }
            TextEffectKind kind = which < kinds.length ? kinds[which] : null;
            apply(state, start, end, kind);
            if (kind != null) Toast.makeText(context, label(kind) + " added. It animates once sent and replaces "
                + "bold or italic on that text.", Toast.LENGTH_LONG).show();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    static void menuItem(MessageComposerState state, Context context, TextContextMenuBuilderScope scope) {
        long selection = state.stagInlineSelection();
        int first = (int) (selection >>> 32), second = (int) selection;
        int start = Math.min(first, second), end = Math.max(first, second);
        String text = state.getText();
        if (start < 0 || end > text.length() || start == end || text.substring(start, end).trim().isEmpty()) return;
        TextContextMenuBuilderScope_androidKt.item(scope, "stag-text-effects", "Text Effects", 0, session -> {
            session.close();
            choose(state, context, text, start, end);
            return Unit.INSTANCE;
        });
    }

    public static Function1<TextContextMenuBuilderScope, Unit> menu(MessageComposerState state,
            Function1<TextContextMenuBuilderScope, Unit> stock, Composer composer) {
        Context context = composer.consume(AndroidCompositionLocals_androidKt.getLocalContext());
        return scope -> {
            // Ahead of the four style toggles, so it is not scrolled out of the overflow list.
            menuItem(state, context, scope);
            stock.invoke(scope);
            return Unit.INSTANCE;
        };
    }

    /** Tints effect ranges in the composer so it is visible which words will animate. */
    public static void decorate(MessageComposerState state, TextFieldBuffer buffer) {
        revision.getValue();
        Draft draft = current(state);
        if (draft == null || draft.spans.isEmpty()) return;
        // Every SpanStyle argument except the background (bit 11) takes its default.
        SpanStyle tint = new SpanStyle(0L, 0L, null, null, null, null, null, 0L, null, null, null,
            0x552196F3L << 32, null, null, 0x37FF, null);
        for (Span span : draft.spans) buffer.addStyle(tint, span.start, span.end);
    }

    public static List<?> runs(MessageComposerState state, List<?> stock) {
        Draft draft = current(state);
        if (draft == null || draft.spans.isEmpty()) return stock;
        List<Object> result = new ArrayList<>();
        int at = 0;
        for (Object run : stock) {
            if (!(run instanceof ContentRun.Text)) {
                at += run instanceof ContentRun.Mention ? ((ContentRun.Mention) run).getDisplayText().length() : 1;
                result.add(run);
                continue;
            }
            ContentRun.Text part = (ContentRun.Text) run;
            String text = part.getText();
            int done = 0;
            for (Span span : draft.spans) {
                int from = Math.max(done, span.start - at), to = Math.min(text.length(), span.end - at);
                if (from >= to) continue;
                if (from > done) result.add(new ContentRun.Text(text.substring(done, from), part.getFormat()));
                result.add(new ContentRun.Text(text.substring(from, to), new RunFormat.Effect(span.kind)));
                done = to;
            }
            if (done == 0) result.add(part);
            else if (done < text.length()) result.add(new ContentRun.Text(text.substring(done), part.getFormat()));
            at += text.length();
        }
        return result;
    }

    public static void annotating(MessageComposerState state) { annotating = state; }

    /** Saves effects inside the stock draft annotations so leaving the chat does not drop them. */
    public static String annotate(String stock) {
        MessageComposerState state = annotating;
        annotating = null;
        revision.getValue();
        Draft draft = state == null ? null : current(state);
        if (draft == null || draft.spans.isEmpty()) return stock;
        try {
            JSONArray saved = new JSONArray();
            for (Span span : draft.spans) saved.put(new JSONArray().put(span.start).put(span.end).put(span.kind.name()));
            return new JSONObject(stock).put(KEY, saved).toString();
        } catch (JSONException unreadable) { return stock; }
    }

    public static void restored(MessageComposerState state, ComposerDraft saved) {
        List<Span> spans = new ArrayList<>();
        int length = saved.getText().length();
        try {
            String annotations = saved.getAnnotations();
            JSONArray stored = annotations == null || annotations.isEmpty() ? null
                : new JSONObject(annotations).optJSONArray(KEY);
            for (int i = 0; stored != null && i < stored.length(); i++) {
                JSONArray item = stored.getJSONArray(i);
                int start = item.getInt(0), end = item.getInt(1);
                if (start >= 0 && start < end && end <= length)
                    spans.add(new Span(start, end, TextEffectKind.valueOf(item.getString(2))));
            }
        } catch (JSONException | IllegalArgumentException unreadable) { spans.clear(); }
        load(state, spans, length);
    }

    /** Stock editing flattens effects to plain text; carry them back into the editor. */
    public static void editing(MessageComposerState state, List<?> runs) {
        List<Span> spans = new ArrayList<>();
        int at = 0;
        for (Object run : runs) {
            if (run instanceof ContentRun.Mention) at += ((ContentRun.Mention) run).getDisplayText().length();
            if (!(run instanceof ContentRun.Text)) continue;
            ContentRun.Text part = (ContentRun.Text) run;
            int end = at + part.getText().length();
            if (part.getFormat() instanceof RunFormat.Effect && end > at)
                spans.add(new Span(at, end, ((RunFormat.Effect) part.getFormat()).getKind()));
            at = end;
        }
        load(state, spans, at);
    }
}
