package com.itta.toggleme.global.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RecentErrorsTest {

    @Test
    void 최근_50건만_최신순으로_보관한다() {
        var recentErrors = new RecentErrors();
        for (int index = 0; index < 55; index++) {
            recentErrors.record("GET", "/" + index, new IllegalStateException());
        }

        assertThat(recentErrors.list()).extracting(RecentErrors.Entry::path)
                .containsExactlyElementsOf(IntStream.iterate(54, index -> index - 1)
                        .limit(50).mapToObj(index -> "/" + index).toList());
    }

    @Test
    void 메시지는_300자로_제한하고_없는_메시지는_null로_보관한다() {
        var recentErrors = new RecentErrors();
        String message = "가".repeat(300);
        recentErrors.record("GET", "/missing-message", new IllegalStateException());
        recentErrors.record("POST", "/long-message", new IllegalArgumentException(message + "나"));
        String prefix = "가".repeat(299);
        recentErrors.record("POST", "/emoji-message", new IllegalArgumentException(prefix + "😀"));

        assertThat(recentErrors.list()).extracting(RecentErrors.Entry::message)
                .containsExactly(prefix, message, null);
    }
}
