package com.jobagent;

import com.jobagent.Model.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks tailored text against the profile in plain code. It catches the claims that matter most and can be
 * verified mechanically: numbers, skills, and technologies from the job ad that you never mentioned.
 */
final class FactGuard {
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.]*");
    private final String corpus;
    private final List<String> jobTech;
    private final List<String> unsupportedTech;

    FactGuard(String profileJson, List<String> jobTechnologies) {
        this.corpus = profileJson.toLowerCase(Locale.ROOT);
        this.jobTech = jobTechnologies.stream().filter(t -> !t.isBlank()).toList();
        this.unsupportedTech = jobTechnologies.stream().filter(t -> !t.isBlank() && !contains(corpus, t)).toList();
    }

    /** Reasons this text is not supported by the profile; empty when it passes. */
    List<String> problems(String text) {
        var out = new ArrayList<String>();
        var m = NUMBER.matcher(text);
        while (m.find()) {
            String n = m.group().replaceAll("[,.]+$", "");
            if (!hasNumber(n)) out.add("number \"" + n + "\" is not in the profile");
        }
        for (String t : unsupportedTech) {
            if (contains(text.toLowerCase(Locale.ROOT), t)) out.add("\"" + t + "\" is not in the profile");
        }
        return out;
    }

    /** Matches "20" in "20+", "20%" or "20k", but not in "120" or "2020". */
    private boolean hasNumber(String n) {
        return Pattern.compile("(?<!\\d)" + Pattern.quote(n) + "(?!\\d)").matcher(corpus).find();
    }

    boolean knowsSkill(String skill) { return contains(corpus, skill); }

    /** Whole-term match, so "Java" does not match "JavaScript" and "C" does not match "C++". */
    private static boolean contains(String haystack, String term) {
        String t = Pattern.quote(term.strip().toLowerCase(Locale.ROOT));
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + t + "(?![\\p{L}\\p{N}+#])").matcher(haystack).find();
    }

    record Result(TailoredResume resume, List<String> problems) {}

    Result check(TailoredDraft d, Profile p) {
        var removed = new ArrayList<String>();
        var skills = new ArrayList<SkillGroup>();
        for (var g : d.skills()) {
            var kept = g.items().stream().filter(s -> {
                if (knowsSkill(s)) return true;
                removed.add("Skill \"" + s + "\": not in the profile");
                return false;
            }).toList();
            if (!kept.isEmpty()) skills.add(new SkillGroup(g.category(), kept));
        }
        addMissedKeywords(skills, p);
        var experience = new ArrayList<Experience>();
        for (int i = 0; i < p.experience().size(); i++) {
            int index = i;
            var original = p.experience().get(i);
            var bullets = d.roles().stream().filter(r -> r.experienceIndex() == index)
                    .flatMap(r -> r.bullets().stream()).filter(b -> passes("Bullet", b, removed)).toList();
            // Every job stays on the resume, so tailoring never opens an employment gap.
            experience.add(new Experience(original.company(), original.title(), original.location(),
                    original.startDate(), original.endDate(), bullets.isEmpty() ? original.bullets() : bullets));
        }
        var projects = d.projectIndexes().stream().distinct().filter(i -> i >= 0 && i < p.projects().size())
                .map(p.projects()::get).toList();
        String headline = passes("Headline", d.headline(), removed) ? d.headline() : p.headline();
        String summary = passes("Summary", d.summary(), removed) ? d.summary() : p.summary();
        String letter = passes("Cover letter", d.coverLetter(), removed) ? d.coverLetter() : "";
        return new Result(new TailoredResume(headline, summary, skills, experience, projects, letter, d.changes(),
                List.copyOf(removed)), removed);
    }

    /** Lists every skill of yours that the job names, since tracking systems often search for exact keywords. */
    private void addMissedKeywords(List<SkillGroup> skills, Profile p) {
        for (var group : p.skills()) {
            for (String skill : group.items()) {
                boolean wanted = jobTech.stream().anyMatch(t -> contains(skill.toLowerCase(Locale.ROOT), t));
                if (!wanted || skills.stream().anyMatch(g -> g.items().stream().anyMatch(skill::equalsIgnoreCase))) {
                    continue;
                }
                int i = 0;
                while (i < skills.size() && !skills.get(i).category().equalsIgnoreCase(group.category())) i++;
                if (i == skills.size()) skills.add(new SkillGroup(group.category(), List.of()));
                var items = new ArrayList<>(skills.get(i).items());
                items.add(skill);
                skills.set(i, new SkillGroup(skills.get(i).category(), List.copyOf(items)));
            }
        }
    }

    private boolean passes(String what, String text, List<String> removed) {
        var problems = problems(text);
        if (problems.isEmpty()) return true;
        String shown = text.length() > 160 ? text.substring(0, 160) + "..." : text;
        removed.add(what + " \"" + shown + "\": " + String.join("; ", problems));
        return false;
    }
}
