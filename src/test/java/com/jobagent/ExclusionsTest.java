package com.jobagent;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.Model.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExclusionsTest {
    private final Exclusions list = new Exclusions(List.of("Globex", " Big Bank ", ""), List.of("Insurance"));

    private static JobAnalysis job(String company, String parent, String industry, String match) {
        return new JobAnalysis(company, "Dev", "", "", List.of(), List.of(), 50, List.of(), List.of(), parent, industry,
                match, WorkArrangement.REMOTE, Fit.YES, "");
    }

    @Test
    void blocksCompaniesTheirBrandsAndIndustries() {
        assertThat(list.match(job("Globex Canada Inc.", "", "Software", ""))).contains("Globex");
        assertThat(list.match(job("Initech", "Globex Corp", "Software", ""))).contains("Globex");
        assertThat(list.match(job("Hooli", "", "Property insurance", ""))).contains("Insurance");
        assertThat(list.match(job("Quiet Brand", null, null, "big bank"))).contains("Big Bank");
        assertThat(list.match("https://jobs.lever.co/big-bank/123")).contains("Big Bank");
    }

    @Test
    void leavesOtherJobsAlone() {
        assertThat(list.match(job("Globexia", "", "Software", ""))).isEmpty();
        assertThat(list.match(job("Acme", "", "Software", "an entry since removed"))).isEmpty();
        assertThat(list.match("https://jobs.lever.co/acme/globex-migration-lead")).isEmpty();
    }
}
