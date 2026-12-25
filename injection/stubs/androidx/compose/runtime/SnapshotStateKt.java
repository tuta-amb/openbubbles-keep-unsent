package androidx.compose.runtime;
import kotlin.coroutines.CoroutineContext;
import kotlinx.coroutines.flow.StateFlow;
public final class SnapshotStateKt {
    public static native <T> State<T> collectAsState(StateFlow<T> flow, CoroutineContext context, Composer composer, int changed, int defaults);
}
