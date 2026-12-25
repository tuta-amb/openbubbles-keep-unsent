package com.localob.messaging.backend.domain;
public final class MergedChat implements Chat {
    public native java.util.List<String> getGuids();
    public native String getGuid();
    public native kotlinx.coroutines.flow.StateFlow<Boolean> getReadReceiptsFlow();
    public native Object setTyping(boolean typing, kotlin.coroutines.Continuation<?> continuation);
}
