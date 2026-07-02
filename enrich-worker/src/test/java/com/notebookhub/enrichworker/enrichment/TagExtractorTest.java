package com.notebookhub.enrichworker.enrichment;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TagExtractorTest {

    private final TagExtractor extractor = new TagExtractor();

    @Test
    void extracts_top_terms_by_frequency() {
        Set<String> tags = extractor.extract(
                "kafka notes",
                "kafka kafka spring spring redis postgres docker gradle");

        assertThat(tags).hasSize(TagExtractor.MAX_TAGS);
        assertThat(tags).contains("kafka", "spring");
    }

    @Test
    void filters_stopwords_numbers_and_short_tokens() {
        Set<String> tags = extractor.extract(null, "the a is 2024 42 x kafka and kafka");

        assertThat(tags).containsExactly("kafka");
    }

    @Test
    void same_input_yields_same_tags() {
        String content = "alpha beta gamma delta epsilon zeta eta theta";
        assertThat(extractor.extract(null, content))
                .containsExactlyElementsOf(extractor.extract(null, content));
    }

    @Test
    void handles_korean_text() {
        Set<String> tags = extractor.extract("카프카 정리", "카프카 컨슈머 카프카 파티션");

        assertThat(tags).contains("카프카");
    }

    @Test
    void empty_content_yields_empty_tags() {
        assertThat(extractor.extract(null, null)).isEmpty();
        assertThat(extractor.extract("", "   ")).isEmpty();
    }
}
