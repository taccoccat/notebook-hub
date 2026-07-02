package com.notebookhub.enrichworker.enrichment;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * 첫 3문장 또는 200자 truncate 요약. TagExtractor와 같은 이유로 LLM/NLP 미사용.
 */
@Component
public class Summarizer {

    static final int MAX_SENTENCES = 3;
    static final int MAX_LENGTH = 200;

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?。])\\s+|\\n+");

    public String summarize(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String[] sentences = SENTENCE_END.split(content.strip(), MAX_SENTENCES + 1);
        StringBuilder summary = new StringBuilder();
        for (int i = 0; i < Math.min(MAX_SENTENCES, sentences.length); i++) {
            if (sentences[i].isBlank()) {
                continue;
            }
            if (!summary.isEmpty()) {
                summary.append(' ');
            }
            summary.append(sentences[i].strip());
        }
        if (summary.length() > MAX_LENGTH) {
            return summary.substring(0, MAX_LENGTH - 1) + "…";
        }
        return summary.toString();
    }
}
