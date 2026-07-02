package com.notebookhub.enrichworker.enrichment;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SummarizerTest {

    private final Summarizer summarizer = new Summarizer();

    @Test
    void takes_first_three_sentences() {
        String summary = summarizer.summarize("One. Two! Three? Four. Five.");

        assertThat(summary).isEqualTo("One. Two! Three?");
    }

    @Test
    void truncates_long_text_with_ellipsis() {
        String summary = summarizer.summarize("word ".repeat(100));

        assertThat(summary).hasSizeLessThanOrEqualTo(Summarizer.MAX_LENGTH);
        assertThat(summary).endsWith("…");
    }

    @Test
    void blank_content_yields_null() {
        assertThat(summarizer.summarize(null)).isNull();
        assertThat(summarizer.summarize("   ")).isNull();
    }

    @Test
    void newlines_split_sentences() {
        String summary = summarizer.summarize("첫 줄\n둘째 줄\n셋째 줄\n넷째 줄");

        assertThat(summary).isEqualTo("첫 줄 둘째 줄 셋째 줄");
    }
}
