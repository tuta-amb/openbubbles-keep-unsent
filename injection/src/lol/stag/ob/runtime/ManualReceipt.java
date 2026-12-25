package lol.stag.ob.runtime;

import android.util.Log;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.runtime.internal.ComposableLambdaKt;
import com.localob.messaging.app.messaging.ConversationViewScreenKt;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.db.Handle;
import com.localob.messaging.backend.domain.Message;
import com.localob.messaging.backend.domain.MergedChat;
import com.localob.messaging.backend.prefs.SetupPrefs;
import com.localob.messaging.backend.rustpush.ReceiptSender;
import com.localob.messaging.backend.rustpush.RustSession;
import java.util.UUID;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function3;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineScope;
import kotlinx.coroutines.CoroutineStart;

public final class ManualReceipt {
    private ManualReceipt() {}

    // Scoped to the initial synchronous portion of the stock sender. It copies this GUID into
    // its coroutine state before its first suspension. There is no override when reading normally.
    private static final ThreadLocal<Target> manualTarget = new ThreadLocal<>();
    private static final Function3<Object, Composer, Integer, Unit> label =
        ComposableLambdaKt.composableLambdaInstance(-1993143046, false,
            (Function3<Object, Composer, Integer, Unit>) (unused, composer, flags) -> {
                ConversationViewScreenKt.stagReceiptLabel(composer);
                return Unit.INSTANCE;
            });

    private static final class Target {
        final Chat chat;
        final String guid;
        Target(Chat chat, String guid) { this.chat = chat; this.guid = guid; }
    }

    public static String receiptGuid(Chat chat) {
        Target override = manualTarget.get();
        if (override != null && override.chat == chat) return override.guid;
        com.localob.messaging.backend.db.Message latest = chat.getDbLatestMessage().getTarget();
        return latest == null ? null : latest.getGuid();
    }

    public static void compose(com.localob.messaging.backend.domain.Chat chat, Message message,
                               CoroutineScope scope, Composer composer) {
        composer.startReplaceGroup(1993143046);
        Chat realChat = resolveChat(chat, message);
        if (realChat != null && Boolean.FALSE.equals(message.isFromMe())) {
            // Watch both native settings; confirm the same precedence again before sending.
            Boolean chatSetting = SnapshotStateKt.collectAsState(realChat.getReadReceiptsFlow(),
                EmptyCoroutineContext.INSTANCE, composer, 0, 0).getValue();
            Boolean globalSetting = SnapshotStateKt.collectAsState(SetupPrefs.INSTANCE.getSendReadReceiptsFlow(),
                EmptyCoroutineContext.INSTANCE, composer, 0, 0).getValue();
            Target target = Boolean.FALSE.equals(chatSetting != null ? chatSetting : globalSetting)
                ? verifiedTarget(realChat, message) : null;
            composer.startReplaceGroup(1993143047);
            if (target != null) {
                Function0<Unit> click = () -> {
                    BuildersKt.launch(scope, EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                        (unused, continuation) -> send(realChat, message, target.guid, continuation));
                    return Unit.INSTANCE;
                };
                ConversationViewScreenKt.stagReceiptButton(click, label, composer);
            }
            composer.endReplaceGroup();
        }
        composer.endReplaceGroup();
    }

    private static Chat resolveChat(com.localob.messaging.backend.domain.Chat displayed, Message message) {
        if (displayed instanceof Chat) return (Chat) displayed;
        // In a merged view, resolve from the displayed record, not the currently selected send route.
        if (!(displayed instanceof MergedChat) || !(message instanceof com.localob.messaging.backend.db.Message)) return null;
        Chat source = ((com.localob.messaging.backend.db.Message) message).getChat().getTarget();
        if (source == null || source.getGuid() == null || !((MergedChat) displayed).getGuids().contains(source.getGuid())) return null;
        return source;
    }

    private static Target verifiedTarget(Chat chat, Message message) {
        if (!Boolean.FALSE.equals(message.isFromMe()) || chat.isGroup() || Boolean.TRUE.equals(chat.isRpSms())) return null;
        String chatId = chat.getGuid();
        String guid = message.getGuid();
        if (chatId == null || !chatId.equals(message.getChatGuid()) || guid == null || guid.length() != 36) return null;
        try {
            if (!UUID.fromString(guid).toString().equalsIgnoreCase(guid)) return null;
            int addresses = 0;
            for (Handle handle : chat.getHandles()) {
                String address = handle.getAddress();
                // The stock sender counts every non-null participant address.
                if (address != null && (++addresses > 1 || address.trim().isEmpty())) return null;
            }
            return addresses == 1 ? new Target(chat, guid) : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static Object send(Chat chat, Message message, String expectedGuid, Continuation<? super Unit> continuation) {
        Boolean chatSetting = chat.getAutoSendReadReceipts();
        if (chatSetting != null ? chatSetting : SetupPrefs.INSTANCE.getSendReadReceipts()) return Unit.INSTANCE;
        Target verified = verifiedTarget(chat, message);
        if (verified == null || !expectedGuid.equals(verified.guid) || manualTarget.get() != null) return Unit.INSTANCE;
        Continuation<Unit> safe = new Continuation<Unit>() {
            @Override public CoroutineContext getContext() { return continuation.getContext(); }
            @Override public void resumeWith(Object result) {
                try { ResultKt.throwOnFailure(result); }
                catch (Exception e) { Log.w("OpenBubblesPatches", "Manual receipt could not be sent"); }
                continuation.resumeWith(Unit.INSTANCE);
            }
        };
        try {
            manualTarget.set(verified);
            return ReceiptSender.INSTANCE.sendReadReceipt(RustSession.INSTANCE.requireCurrent(), chat, true, safe);
        } catch (Exception e) {
            Log.w("OpenBubblesPatches", "Manual receipt could not be sent");
            return Unit.INSTANCE;
        } finally {
            manualTarget.remove();
        }
    }
}
