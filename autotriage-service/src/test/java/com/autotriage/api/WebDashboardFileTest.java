package com.autotriage.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WebDashboardFileTest {

    @Test
    @DisplayName("static/index.html is bundled and matches Architecture Section 11 SRE Console specifications")
    void indexHtmlMatchesSection11Specifications() throws Exception {
        InputStream is = getClass().getResourceAsStream("/static/index.html");
        assertThat(is).isNotNull();

        String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);

        assertThat(content).contains("AutoTriage Autonomous SRE Console");
        assertThat(content).contains("Root Cause Diagnosis");
        assertThat(content).contains("Evaluated Hypotheses");
        assertThat(content).contains("Investigation Audit Trail");
        assertThat(content).contains("Bounded Execution Budget");
        assertThat(content).contains("Recommended Remediation");
        assertThat(content).contains("/api/v1/incidents");
        assertThat(content).contains("/api/v1/incidents/${id}/diagnosis");
        assertThat(content).contains("/api/v1/incidents/${id}/timeline");
    }
}
