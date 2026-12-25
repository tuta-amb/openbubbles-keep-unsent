package com.localob.messaging.backend.domain;
import kotlin.coroutines.Continuation;
import kotlinx.coroutines.flow.StateFlow;
public interface Attachment {
    StateFlow<String> getLocalPathFlow();
    Object download(Continuation<? super Boolean> continuation);
}
