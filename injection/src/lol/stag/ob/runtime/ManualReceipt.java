package lol.stag.ob.runtime;

import android.util.Log;
import androidx.compose.runtime.Composer;
import android.os.SystemClock;
import androidx.compose.runtime.internal.ComposableLambdaKt;
import com.localob.messaging.app.messaging.ConversationViewScreenKt;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.db.Handle;
import com.localob.messaging.backend.domain.Message;
import com.localob.messaging.backend.domain.MergedChat;
import com.localob.messaging.backend.rust.CertifiedContext;
import com.localob.messaging.backend.rust.MessageInst;
import com.localob.messaging.backend.rust.MessageType;
import com.localob.messaging.backend.rust.PushChatMessage;
import com.localob.messaging.backend.rust.SharedPushStateHandle;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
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
    private static final ThreadLocal<Pending> manualDelivery = new ThreadLocal<>();
    private static final long TTL_MS = 15 * 60_000L;
    private static final Map<String, Pending> pending = new LinkedHashMap<>();
    private static final Function3<Object, Composer, Integer, Unit> readLabel = label(-1993143046, "Send read receipt");
    private static final Function3<Object, Composer, Integer, Unit> deliveredLabel = label(-1993143045, "Mark delivered");

    private static Function3<Object, Composer, Integer, Unit> label(int key, String text) {
        return ComposableLambdaKt.composableLambdaInstance(key, false,
            (Function3<Object, Composer, Integer, Unit>) (unused, composer, flags) -> {
                ConversationViewScreenKt.stagReceiptLabel(text, composer);
                return Unit.INSTANCE;
            });
    }

    private static final class Pending {
        final MessageInst event;
        final SharedPushStateHandle session;
        final String chat;
        final long stored = SystemClock.elapsedRealtime();
        Pending(MessageInst event, SharedPushStateHandle session, String chat) {
            this.event = event;
            this.session = session;
            this.chat = chat;
        }
    }

    private static String key(String guid) { return guid.toUpperCase(Locale.ROOT); }

    /** Preserve transport certification. Only change whether the sender sees delivery. */
    public static boolean notifyDelivery(MessageInst event, Chat chat, boolean requested,
                                         CertifiedContext certification, SharedPushStateHandle session) {
        Pending manual = manualDelivery.get();
        if (manual != null && manual.event == event) {
            return requested && certification == null && session == manual.session &&
                chat != null && manual.chat.equals(chat.getGuid());
        }
        if (!requested) return false;
        if (ReceiptModes.effective(chat) != ReceiptModes.NONE) return true;
        // Only hold ordinary delivery events. Do not re-submit certification after the app has acknowledged it.
        if (certification == null && session != null && chat != null && chat.getGuid() != null && !chat.isGroup() &&
            !event.getVerificationFailed() && event.getId() != null && event.getSender() != null &&
            event.getMessage() instanceof PushChatMessage.Message &&
            ((PushChatMessage.Message) event.getMessage()).getV1().getService() instanceof MessageType.IMessage) {
            synchronized (pending) {
                prune();
                pending.put(key(event.getId()), new Pending(event, session, chat.getGuid()));
                while (pending.size() > 64) pending.remove(pending.keySet().iterator().next());
            }
        }
        return false;
    }

    private static void prune() {
        long cutoff = SystemClock.elapsedRealtime() - TTL_MS;
        pending.values().removeIf(value -> value.stored < cutoff);
    }

    private static Pending pendingFor(Target target, SharedPushStateHandle session, boolean consume) {
        synchronized (pending) {
            prune();
            String id = key(target.guid);
            Pending entry = pending.get(id);
            if (entry == null || entry.session != session || !entry.chat.equals(target.chat.getGuid())) return null;
            return consume ? pending.remove(id) : entry;
        }
    }

    private static SharedPushStateHandle sessionOrNull() {
        try { return RustSession.INSTANCE.requireCurrent(); }
        catch (RuntimeException unavailable) { return null; }
    }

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
            DisplaySettings.observe();
            int mode = ReceiptModes.effective(realChat);
            Target target = mode != ReceiptModes.READ ? verifiedTarget(realChat, message) : null;
            composer.startReplaceGroup(1993143047);
            if (target != null) {
                Function0<Unit> read = () -> {
                    BuildersKt.launch(scope, EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                        (unused, continuation) -> send(realChat, message, target.guid, continuation));
                    return Unit.INSTANCE;
                };
                ConversationViewScreenKt.stagReceiptButton(read, readLabel, composer);
                composer.startReplaceGroup(1993143048);
                if (mode == ReceiptModes.NONE && pendingFor(target, sessionOrNull(), false) != null) {
                    Function0<Unit> delivered = () -> {
                        BuildersKt.launch(scope, EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                            (unused, continuation) -> sendDelivered(realChat, message, target.guid, continuation));
                        return Unit.INSTANCE;
                    };
                    ConversationViewScreenKt.stagReceiptButton(delivered, deliveredLabel, composer);
                }
                composer.endReplaceGroup();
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
        if (ReceiptModes.effective(chat) == ReceiptModes.READ) return Unit.INSTANCE;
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

    private static Object sendDelivered(Chat chat, Message message, String guid, Continuation<? super Unit> continuation) {
        if (ReceiptModes.effective(chat) != ReceiptModes.NONE || manualDelivery.get() != null) return Unit.INSTANCE;
        Target target = verifiedTarget(chat, message);
        if (target == null || !guid.equals(target.guid)) return Unit.INSTANCE;
        SharedPushStateHandle session = sessionOrNull();
        if (session == null) return Unit.INSTANCE;
        Pending entry = pendingFor(target, session, true);
        if (entry == null) return Unit.INSTANCE;
        DisplaySettings.invalidate();
        Continuation<Unit> safe = new Continuation<Unit>() {
            @Override public CoroutineContext getContext() { return continuation.getContext(); }
            @Override public void resumeWith(Object result) {
                try { ResultKt.throwOnFailure(result); }
                catch (Exception e) { Log.w("OpenBubblesPatches", "Manual delivery receipt could not be sent"); }
                continuation.resumeWith(Unit.INSTANCE);
            }
        };
        try {
            manualDelivery.set(entry);
            return ReceiptSender.INSTANCE.markCertified(session, entry.event, safe);
        } catch (Exception e) {
            Log.w("OpenBubblesPatches", "Manual delivery receipt could not be sent");
            return Unit.INSTANCE;
        } finally {
            manualDelivery.remove();
        }
    }
}
