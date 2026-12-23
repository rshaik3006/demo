package com.jobagent;

import com.jobagent.Model.JobAnalysis;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Companies and industries the user never wants to apply to. */
public record Exclusions(List<String> companies, List<String> industries) {
    public Exclusions {
        companies = clean(companies);
        industries = clean(industries);
    }

    /** The entry that rules out this job, judged by its analysis. */
    Optional<String> match(JobAnalysis a) {
        // exclusionMatch is Claude's judgement, which also catches subsidiaries and brands with other names.
        // It only counts while that entry is still on the list.
        return Stream.concat(
                companies.stream().filter(c -> has(a.company(), c) || has(a.parentCompany(), c)
                        || c.equalsIgnoreCase(a.exclusionMatch())),
                industries.stream().filter(i -> has(a.industry(), i) || has(a.company(), i)
                        || i.equalsIgnoreCase(a.exclusionMatch()))).findFirst();
    }

    /** A company entry visible in the link itself, such as jobs.lever.co/acme-corp/123. */
    Optional<String> match(String url) {
        if (url == null) return Optional.empty();
        var parts = url.toLowerCase(Locale.ROOT).replaceFirst("^https?://", "").split("[/.?&=]");
        return companies.stream().filter(c -> Stream.of(parts).anyMatch(p -> squash(p).equals(squash(c))))
                .findFirst();
    }

    void check(Optional<String> match) {
        match.ifPresent(m -> {
            throw new IllegalStateException("Skipped: \"" + m + "\" is on your do-not-apply list.");
        });
    }

    private static boolean has(String text, String term) {
        return text != null && Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(term.toLowerCase(Locale.ROOT))
                + "(?![\\p{L}\\p{N}])").matcher(text.toLowerCase(Locale.ROOT)).find();
    }

    private static String squash(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    private static List<String> clean(List<String> items) {
        return items == null ? List.of() : items.stream().map(String::strip).filter(s -> !squash(s).isEmpty())
                .distinct().toList();
    }
}
