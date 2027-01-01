package com.localob.messaging.backend.db;

public abstract class Attachment implements com.localob.messaging.backend.domain.Attachment {
    public Long getTotalBytes() { throw new UnsupportedOperationException(); }
}
