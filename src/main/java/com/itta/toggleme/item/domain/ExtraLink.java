package com.itta.toggleme.item.domain;

public record ExtraLink(String url, String memo) {

    public ExtraLink {
        if (memo != null && memo.isBlank()) {
            memo = null;
        }
    }
}
