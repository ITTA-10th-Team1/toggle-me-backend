package com.itta.toggleme.member.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ConsentType {
    TERMS(true),
    PRIVACY(true),
    AGE_14(true),
    AI_PHOTO(false);

    private final boolean required;
}
