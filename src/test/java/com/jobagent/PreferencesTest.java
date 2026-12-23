package com.jobagent;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobagent.Model.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreferencesTest {
    private final Preferences rules = new Preferences(true, "Canada");

    private static Job job(WorkArrangement w, Fit fit, String type) {
        var job = new Job();
        job.checkedCountry = "Canada";
        job.analysis = new JobAnalysis("Acme", "Dev", "", "", List.of(), List.of(), 50, List.of(), List.of(), "", "",
                "", w, fit, type);
        return job;
    }

    @Test
    void refusesHybridOnsiteAndOtherCountries() {
        assertThatThrownBy(() -> rules.check(job(WorkArrangement.HYBRID, Fit.YES, ""))).hasMessageContaining("hybrid");
        assertThatThrownBy(() -> rules.check(job(WorkArrangement.ONSITE, Fit.YES, ""))).hasMessageContaining("on-site");
        assertThatThrownBy(() -> rules.check(job(WorkArrangement.REMOTE, Fit.NO, ""))).hasMessageContaining("Canada");
    }

    @Test
    void acceptsAnyEmploymentTypeAndKeepsUnclearPostings() {
        for (String type : List.of("Full-time", "Part-time", "Contract", "")) {
            assertThatCode(() -> rules.check(job(WorkArrangement.REMOTE, Fit.YES, type))).doesNotThrowAnyException();
        }
        assertThatCode(() -> rules.check(job(WorkArrangement.UNCLEAR, Fit.UNCLEAR, ""))).doesNotThrowAnyException();
        assertThatCode(() -> new Preferences(false, "").check(job(WorkArrangement.ONSITE, Fit.NO, "")))
                .doesNotThrowAnyException();
    }
}
