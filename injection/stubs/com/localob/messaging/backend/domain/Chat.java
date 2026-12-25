package com.localob.messaging.backend.domain;

public interface Chat {
    String getGuid();
    Object setTyping(boolean typing, kotlin.coroutines.Continuation<?> continuation);
}
