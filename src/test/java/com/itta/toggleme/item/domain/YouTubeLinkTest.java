package com.itta.toggleme.item.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.itta.toggleme.item.exception.ItemLinkInvalidException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class YouTubeLinkTest {

    @ParameterizedTest
    @CsvSource({
            "https://youtube.com/watch?t=2&v=dQw4w9WgXcQ#video, /watch?v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ?si=abc, /watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share, /shorts/dQw4w9WgXcQ",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ&list=other, /watch?v=dQw4w9WgXcQ"
    })
    void 유튜브_영상_주소를_정규화한다(String input, String path) {
        YouTubeLink link = YouTubeLink.parse(input);

        assertThat(link.url()).isEqualTo("https://www.youtube.com" + path);
        assertThat(link.videoId()).isEqualTo("dQw4w9WgXcQ");
        assertThat(link.thumbnailUrl()).isEqualTo("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://youtube.com.example.org/watch?v=dQw4w9WgXcQ",
            "https://example.org/watch?v=dQw4w9WgXcQ",
            "file://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://example.org@youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com:8443/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/playlist?list=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?list=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&v=abcdefghijk",
            "https://youtu.be/dQw4w9WgXc",
            "https://youtu.be/dQw4w9WgXcQ1",
            "https://youtube.com/shorts/dQw4w9WgXc!",
            "https://youtu.be/dQw4w9WgXcQ/extra",
            "https://youtu.be",
            "invalid url"
    })
    void 허용하지_않는_주소와_영상_ID는_거부한다(String input) {
        assertThatThrownBy(() -> YouTubeLink.parse(input)).isInstanceOf(ItemLinkInvalidException.class);
    }
}
