package lol.stag.ob.runtime;

import android.util.Log;
import androidx.compose.runtime.Composer;
import androidx.compose.ui.graphics.Shape;
import com.localob.messaging.app.messaging.ChatListScreenKt;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.db.Handle;
import com.localob.messaging.backend.rustpush.ReceiptSender;
import com.localob.messaging.backend.rustpush.RustSession;
import java.util.List;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function2;
import kotlin.jvm.functions.Function3;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineScope;
import kotlinx.coroutines.CoroutineStart;

public final class ManualReceipt {
    private ManualReceipt() {}

    public static void addMenuItem(List<Function3<Shape, Composer, Integer, Unit>> rows,
                                   Function0<?> dismiss, CoroutineScope scope,
                                   com.localob.messaging.backend.domain.Chat target) {
        // Don't guess which service/child the user's click refers to in a merged chat.
        if (!(target instanceof Chat)) return;
        Chat chat = (Chat) target;
        if (!hasOneRecipient(chat)) return;
        Function2<Composer, Integer, Unit> label = (composer, flags) -> {
            ChatListScreenKt.stagReceiptLabel(composer, flags);
            return Unit.INSTANCE;
        };
        Function0<Unit> click = () -> {
            BuildersKt.launch(scope, EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                (unused, continuation) -> send(chat, continuation));
            dismiss.invoke();
            return Unit.INSTANCE;
        };
        rows.add((shape, composer, changed) -> {
            ChatListScreenKt.stagReceiptRow(click, label, shape, composer, changed);
            return Unit.INSTANCE;
        });
    }

    private static boolean hasOneRecipient(Chat chat) {
        if (Boolean.TRUE.equals(chat.isRpSms())) return false;
        // The stock sender sends no participant receipt to chats with multiple addresses.
        try {
            int addresses = 0;
            for (Handle handle : chat.getHandles()) {
                String address = handle.getAddress();
                if (address != null && !address.trim().isEmpty() && ++addresses > 1) return false;
            }
            return addresses == 1;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static Object send(Chat chat, Continuation<? super Unit> continuation) {
        if (!hasOneRecipient(chat)) return Unit.INSTANCE;
        // Match the stock receipt operation; pass true only on this explicit menu action.
        Continuation<Unit> safe = new Continuation<Unit>() {
            @Override public CoroutineContext getContext() { return continuation.getContext(); }
            @Override public void resumeWith(Object result) {
                try { ResultKt.throwOnFailure(result); }
                catch (Exception e) { Log.w("OpenBubblesPatches", "Manual receipt could not be sent"); }
                continuation.resumeWith(Unit.INSTANCE);
            }
        };
        try {
            return ReceiptSender.INSTANCE.sendReadReceipt(RustSession.INSTANCE.requireCurrent(), chat, true, safe);
        } catch (Exception e) {
            Log.w("OpenBubblesPatches", "Manual receipt could not be sent");
            return Unit.INSTANCE;
        }
    }
}
