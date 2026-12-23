package com.jobagent;

import com.jobagent.Model.Fit;
import com.jobagent.Model.Job;
import com.jobagent.Model.WorkArrangement;

/** Rules every job must meet. An empty country means any country. */
public record Preferences(boolean remoteOnly, String country) {
    public Preferences {
        country = country == null ? "" : country.strip();
    }

    /** Refuses a job that clearly breaks a rule. An unclear posting is kept, and the page says what to check. */
    void check(Job job) {
        var a = job.analysis;
        if (remoteOnly && (a.workArrangement() == WorkArrangement.HYBRID
                || a.workArrangement() == WorkArrangement.ONSITE)) {
            throw new IllegalStateException("Skipped: this job is " + (a.workArrangement() == WorkArrangement.HYBRID
                    ? "hybrid" : "on-site") + ", and you want remote only.");
        }
        // The verdict was about one country, so it says nothing once you change the country.
        if (!country.isEmpty() && a.countryFit() == Fit.NO && country.equalsIgnoreCase(job.checkedCountry)) {
            throw new IllegalStateException("Skipped: this job is not open to people working in " + country + ".");
        }
    }

    String describe() {
        return (remoteOnly ? "Fully remote only, not hybrid." : "Any work arrangement.")
                + (country.isEmpty() ? "" : " Must be open to someone living and working in " + country + ".")
                + " Any employment type: full-time, part-time or contract.";
    }
}
