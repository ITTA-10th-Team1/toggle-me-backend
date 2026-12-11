package com.itta.toggleme.global.validation;

import com.itta.toggleme.global.exception.ContentNotAllowedException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class DisallowedWordFilter {

    private static final Pattern WHITESPACE = Pattern.compile("\\s", Pattern.UNICODE_CHARACTER_CLASS);

    private final List<String> words;

    public DisallowedWordFilter() {
        ClassPathResource resource = new ClassPathResource("disallowed-words.txt");
        try (var input = resource.getInputStream();
             var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            words = reader.lines()
                    .map(DisallowedWordFilter::normalize)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("금칙어 목록을 읽을 수 없습니다.", e);
        }
    }

    public void validate(String text) {
        if (text != null) {
            String normalized = normalize(text);
            if (words.stream().anyMatch(normalized::contains)) {
                throw new ContentNotAllowedException();
            }
        }
    }

    private static String normalize(String text) {
        return WHITESPACE.matcher(text).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
