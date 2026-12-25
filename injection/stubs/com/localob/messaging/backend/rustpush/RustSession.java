package com.localob.messaging.backend.rustpush;

import com.localob.messaging.backend.rust.SharedPushStateHandle;

public final class RustSession {
    public static RustSession INSTANCE;
    public native SharedPushStateHandle requireCurrent();
    public native SharedPushStateHandle getCurrent();
    public native kotlinx.coroutines.CoroutineScope getScope();
}
