package com.itta.toggleme.item.domain;

import com.itta.toggleme.item.exception.ItemLinkInvalidException;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

public record YouTubeLink(String url, String thumbnailUrl, String videoId) {

    private static final String YOUTUBE_URL = "https://www.youtube.com";
    private static final String WATCH_PATH = "/watch";
    private static final String WATCH_VIDEO_PATH = WATCH_PATH + "?v=";
    private static final String SHORTS_PATH = "/shorts/";
    private static final Pattern VIDEO_ID = Pattern.compile("[A-Za-z0-9_-]{11}");

    public static YouTubeLink parse(String input) {
        if (input == null) {
            throw new ItemLinkInvalidException();
        }
        URI uri;
        try {
            uri = URI.create(input);
        } catch (IllegalArgumentException e) {
            throw new ItemLinkInvalidException();
        }
        String host = uri.getHost();
        boolean http = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
        if (!http || host == null || !host.equalsIgnoreCase(uri.getRawAuthority())) {
            throw new ItemLinkInvalidException();
        }

        String path = uri.getRawPath();
        if (path.isEmpty()) {
            throw new ItemLinkInvalidException();
        }
        return switch (host.toLowerCase(Locale.ROOT)) {
            case "youtu.be" -> fromVideoId(WATCH_VIDEO_PATH, path.substring(1));
            case "youtube.com", "www.youtube.com", "m.youtube.com" -> {
                if (WATCH_PATH.equals(path)) {
                    yield fromVideoId(WATCH_VIDEO_PATH, watchVideoId(uri.getRawQuery()));
                }
                if (path.startsWith(SHORTS_PATH)) {
                    yield fromVideoId(SHORTS_PATH, path.substring(SHORTS_PATH.length()));
                }
                throw new ItemLinkInvalidException();
            }
            default -> throw new ItemLinkInvalidException();
        };
    }

    private static String watchVideoId(String query) {
        String videoId = null;
        if (query != null) {
            for (String param : query.split("&")) {
                if (param.startsWith("v=")) {
                    if (videoId != null) {
                        throw new ItemLinkInvalidException();
                    }
                    videoId = param.substring(2);
                }
            }
        }
        return videoId;
    }

    private static YouTubeLink fromVideoId(String path, String videoId) {
        if (videoId == null || !VIDEO_ID.matcher(videoId).matches()) {
            throw new ItemLinkInvalidException();
        }
        String thumbnailUrl = "https://i.ytimg.com/vi/" + videoId + "/hqdefault.jpg";
        return new YouTubeLink(YOUTUBE_URL + path + videoId, thumbnailUrl, videoId);
    }
}
