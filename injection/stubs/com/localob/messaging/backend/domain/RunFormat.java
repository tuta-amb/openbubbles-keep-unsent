package com.localob.messaging.backend.domain;
public interface RunFormat {
    final class Effect implements RunFormat {
        public Effect(TextEffectKind kind) {}
        public native TextEffectKind getKind();
    }
}
