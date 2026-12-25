package androidx.compose.foundation.text.contextmenu.modifier;
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope;
import androidx.compose.ui.Modifier;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
public final class TextContextMenuModifierKt {
    public static native Modifier appendTextContextMenuComponents(Modifier modifier, Function1<TextContextMenuBuilderScope, Unit> builder);
}
