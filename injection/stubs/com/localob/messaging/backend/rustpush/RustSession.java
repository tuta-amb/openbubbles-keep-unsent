package com.localob.messaging.backend.rustpush;

import com.localob.messaging.backend.rust.SharedPushStateHandle;

public final class RustSession {
    public static RustSession INSTANCE;
    public native SharedPushStateHandle requireCurrent();
}
