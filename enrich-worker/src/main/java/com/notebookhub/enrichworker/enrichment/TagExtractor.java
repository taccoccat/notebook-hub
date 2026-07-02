package com.notebookhub.enrichworker.enrichment;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 빈도 기반 단순 태그 추출 (top 5).
 * 의도적으로 NLP를 쓰지 않음 — 이 프로젝트의 학습 대상은 파이프라인이지 추출 정확도가 아님.
 * 한국어는 조사가 붙은 어절 단위로 집계되는 한계가 있으나 그대로 수용.
 */
@Component
public class TagExtractor {

    static final int MAX_TAGS = 5;
    static final int MIN_TOKEN_LENGTH = 2;

    private static final Pattern TOKEN_SPLIT = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern ALL_DIGITS = Pattern.compile("\\p{N}+");

    private static final Set<String> STOPWORDS = Set.of(
            "the", "a", "an", "and", "or", "but", "is", "are", "was", "were", "be", "been",
            "to", "of", "in", "on", "for", "with", "at", "by", "from", "as", "it", "its",
            "this", "that", "these", "those", "not", "no", "so", "if", "then", "than",
            "there", "here", "when", "what", "which", "who", "how", "why", "can", "will",
            "그리고", "그러나", "하지만", "그래서", "또는", "및", "등", "수", "것", "때문"
    );

    public Set<String> extract(String title, String content) {
        String text = (title == null ? "" : title) + " " + (content == null ? "" : content);

        Map<String, Long> frequency = TOKEN_SPLIT.splitAsStream(text.toLowerCase(Locale.ROOT))
                .filter(t -> t.length() >= MIN_TOKEN_LENGTH)
                .filter(t -> !STOPWORDS.contains(t))
                .filter(t -> !ALL_DIGITS.matcher(t).matches())
                .collect(Collectors.groupingBy(t -> t, HashMap::new, Collectors.counting()));

        // 빈도 내림차순, 동률은 사전순 — 같은 입력이면 항상 같은 태그 (재처리 멱등성)
        return frequency.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Long>>comparingLong(e -> -e.getValue())
                        .thenComparing(Map.Entry::getKey))
                .limit(MAX_TAGS)
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
