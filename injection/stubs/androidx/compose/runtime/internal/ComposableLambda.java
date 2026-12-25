package androidx.compose.runtime.internal;
import androidx.compose.runtime.Composer;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import kotlin.jvm.functions.Function3;
public interface ComposableLambda extends Function2<Composer, Integer, Unit>, Function3<Object, Composer, Integer, Unit> {}
