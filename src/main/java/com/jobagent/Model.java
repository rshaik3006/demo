package com.jobagent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Everything the agent stores or asks Claude to return. */
public final class Model {
    private Model() {}

    // ---- Who you are (the only source of facts for resumes and forms) ----

    public record Link(String label, String url) {}
    public record SkillGroup(String category, List<String> items) {}
    public record Experience(String company, String title, String location, String startDate, String endDate,
                             List<String> bullets) {}
    public record Education(String institution, String degree, String dates) {}
    public record Project(String name, String description, List<String> technologies) {}

    public record Profile(String fullName, String email, String phone, String location, List<Link> links,
                          String headline, String summary, List<String> currentResponsibilities,
                          List<SkillGroup> skills, List<Experience> experience, List<Education> education,
                          List<String> certifications, List<Project> projects) {}

    /** A reusable answer to an application question, such as notice period or work authorization. */
    public record Answer(String question, String answer) {}

    // ---- A job and what was prepared for it ----

    public record JobAnalysis(String company, String title, String location, String summary,
                              List<String> mustHaves, List<String> technologies, int matchScore,
                              List<String> strengths, List<String> gaps, String parentCompany,
                              String industry, String exclusionMatch,
                              WorkArrangement workArrangement, Fit countryFit, String employmentType) {}

    public enum WorkArrangement { REMOTE, HYBRID, ONSITE, UNCLEAR }
    public enum Fit { YES, NO, UNCLEAR }

    /** What Claude writes. Employers, titles and dates are not here: code copies them from the profile. */
    public record TailoredDraft(String headline, String summary, List<SkillGroup> skills,
                                List<TailoredRole> roles, List<Integer> projectIndexes, String coverLetter,
                                List<String> changes) {}
    public record TailoredRole(int experienceIndex, List<String> bullets) {}

    public record TailoredResume(String headline, String summary, List<SkillGroup> skills,
                                 List<Experience> experience, List<Project> projects, String coverLetter,
                                 List<String> changes, List<String> removedByFactCheck) {}

    public enum Status { SAVED, TAILORED, FILLING, NEEDS_ANSWERS, READY_TO_SUBMIT, SUBMITTED, FAILED }

    public static class Job {
        public String id;
        public String url;
        public String description;
        public JobAnalysis analysis;
        public String checkedCountry = "";
        public TailoredResume resume;
        public Status status = Status.SAVED;
        public String message = "";
        public List<String> openQuestions = new ArrayList<>();
        public Instant createdAt = Instant.now();
    }

    // ---- Filling in a form ----

    public record FormField(String id, String type, String label, boolean required, List<String> options) {}

    public enum Source { PROFILE, SAVED_ANSWER, WRITTEN, NONE }
    public record FieldValue(String fieldId, String value, Source source) {}
    public record FillPlan(List<FieldValue> fields) {}
}
