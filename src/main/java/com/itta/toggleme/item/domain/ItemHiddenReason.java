package com.itta.toggleme.item.domain;

public enum ItemHiddenReason {
    AUTO,
    CHILD_SAFETY,
    ADMIN,
    ADMIN_CHILD_SAFETY;

    public boolean isQuarantined() {
        return this == CHILD_SAFETY || this == ADMIN_CHILD_SAFETY;
    }
}
