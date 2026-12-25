package com.localob.messaging.backend.rustpush;

import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.rust.SharedPushStateHandle;
import kotlin.coroutines.Continuation;
import kotlin.Unit;

public final class ReceiptSender {
    public static ReceiptSender INSTANCE;
    public native Object sendReadReceipt(SharedPushStateHandle session, Chat chat, boolean notifyOthers,
                                          Continuation<? super Unit> continuation);
}
