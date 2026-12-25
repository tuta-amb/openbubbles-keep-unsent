package kotlinx.coroutines;

import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.jvm.functions.Function2;

public final class BuildersKt {
    public static native Job launch(CoroutineScope scope, CoroutineContext context, CoroutineStart start,
                                     Function2<CoroutineScope, Continuation<? super Unit>, Object> body);
}
