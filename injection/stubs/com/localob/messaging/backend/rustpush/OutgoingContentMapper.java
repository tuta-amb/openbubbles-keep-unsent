package com.localob.messaging.backend.rustpush;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.rust.SharedPushStateHandle;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
public final class OutgoingContentMapper {
    public static OutgoingContentMapper INSTANCE;
    public native Object setTyping(SharedPushStateHandle session, Chat chat, boolean active, Continuation<? super Unit> continuation);
}
