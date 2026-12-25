package com.localob.messaging.backend.domain;

public interface Chat {
    String getGuid();
    kotlinx.coroutines.flow.StateFlow<Boolean> getReadReceiptsFlow();
    Object setTyping(boolean typing, kotlin.coroutines.Continuation<?> continuation);
}
