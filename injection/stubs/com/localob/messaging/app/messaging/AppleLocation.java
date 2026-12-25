package com.localob.messaging.app.messaging;

public final class AppleLocation {
    public static AppleLocation INSTANCE;
    public native String toVcf(double latitude, double longitude);
}
