package com.itta.toggleme.global.validation;

import com.itta.toggleme.global.exception.ContentNotAllowedException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class DisallowedWordFilter {

    // 짧은 욕설이 질병신고, Scunthorpe 같은 일반 표현에 포함될 수 있다.
    private static final Set<String> WHOLE_WORDS = Set.of("병신", "cunt");

    private final List<Pattern> words;

    public DisallowedWordFilter() {
        ClassPathResource resource = new ClassPathResource("disallowed-words.txt");
        try (var input = resource.getInputStream();
             var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            words = reader.lines()
                    .map(String::strip)
                    .map(word -> word.toLowerCase(Locale.ROOT))
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(word -> Pattern.compile(WHOLE_WORDS.contains(word)
                            ? "\\b" + Pattern.quote(word) + "\\b"
                            : Pattern.quote(word), Pattern.UNICODE_CHARACTER_CLASS))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("금칙어 목록을 읽을 수 없습니다.", e);
        }
    }

    public void validate(String text) {
        if (containsDisallowedWord(text)) {
            throw new ContentNotAllowedException();
        }
    }

    public boolean containsDisallowedWord(String text) {
        if (text == null) {
            return false;
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        return words.stream().anyMatch(word -> word.matcher(normalized).find());
    }
}
