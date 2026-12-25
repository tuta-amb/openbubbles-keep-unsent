package com.localob.messaging.app.messaging.composer;

public final class MessageComposerState {
    public native void addAttachment(PendingAttachment attachment);
    public native String getText();
    public native long stagInlineSelection();
}
