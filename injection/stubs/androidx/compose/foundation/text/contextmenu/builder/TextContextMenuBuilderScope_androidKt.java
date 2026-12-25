package androidx.compose.foundation.text.contextmenu.builder;
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
public final class TextContextMenuBuilderScope_androidKt {
    public static native void item(TextContextMenuBuilderScope scope, Object key, String label, int icon,
                                   Function1<TextContextMenuSession, Unit> onClick);
}
