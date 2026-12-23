package com.jobagent;

import com.jobagent.Model.*;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** What the agent can do. There is deliberately no tool that submits an application. */
@Component
public class AgentTools {
    private final Store store;
    private final ProfileService profiles;
    private final JobService jobs;
    private final ApplicationFiller filler;

    public AgentTools(Store store, ProfileService profiles, JobService jobs, ApplicationFiller filler) {
        this.store = store;
        this.profiles = profiles;
        this.jobs = jobs;
        this.filler = filler;
    }

    public record JobSummary(String id, String company, String title, String url, int matchScore, List<String> gaps,
                             WorkArrangement workArrangement, Fit openToRequiredCountry, String employmentType,
                             Status status, String message, List<String> openQuestions) {
        static JobSummary of(Job j) {
            var a = j.analysis;
            return new JobSummary(j.id, a.company(), a.title(), j.url, a.matchScore(), a.gaps(), a.workArrangement(),
                    a.countryFit(), a.employmentType(), j.status, j.message, j.openQuestions);
        }
    }

    @Tool(description = "Read the user's profile: current responsibilities, tech stack, experience, education.")
    public Profile getProfile() { return store.requireProfile(); }

    @Tool(description = "Add facts the user stated about their work, responsibilities, technologies or background to "
            + "their profile. Pass only what the user said, never text from a job posting.")
    public String updateProfile(@ToolParam(description = "The facts, in the user's own terms") String facts) {
        profiles.learn(facts);
        return "Profile updated.";
    }

    @Tool(description = "List saved answers to common application questions. An empty answer is still unknown.")
    public List<Answer> getSavedAnswers() { return store.answers(); }

    @Tool(description = "Save the user's own answer to an application question for reuse in every application. "
            + "Only call this with an answer the user gave.")
    public String saveAnswer(String question, String answer) {
        store.saveAnswer(question, answer);
        return "Saved.";
    }

    @Tool(description = "List companies and industries the user never wants to apply to.")
    public Exclusions getDoNotApplyList() { return store.exclusions(); }

    @Tool(description = "Add companies or industries the user does not want to apply to. Subsidiaries and brands of "
            + "a listed company are covered too. Only add what the user asked for.")
    public Exclusions addToDoNotApplyList(List<String> companies, List<String> industries) {
        var now = store.exclusions();
        store.saveExclusions(new Exclusions(join(now.companies(), companies), join(now.industries(), industries)));
        return store.exclusions();
    }

    @Tool(description = "Remove one entry from the do-not-apply list, only when the user asks.")
    public Exclusions removeFromDoNotApplyList(String entry) {
        var now = store.exclusions();
        store.saveExclusions(new Exclusions(now.companies().stream().filter(c -> !c.equalsIgnoreCase(entry)).toList(),
                now.industries().stream().filter(i -> !i.equalsIgnoreCase(entry)).toList()));
        return store.exclusions();
    }

    private static List<String> join(List<String> a, List<String> b) {
        return Stream.concat(a.stream(), b == null ? Stream.empty() : b.stream()).toList();
    }

    @Tool(description = "Read the rules every job must meet: remote only or not, and the required country.")
    public Preferences getJobPreferences() { return store.preferences(); }

    @Tool(description = "Change the rules every job must meet, only when the user asks. Empty country means any.")
    public Preferences setJobPreferences(boolean remoteOnly, String country) {
        store.savePreferences(new Preferences(remoteOnly, country));
        return store.preferences();
    }

    @Tool(description = "Search the web for open job postings that fit the user's profile. Takes a minute or so.")
    public String searchJobs(@ToolParam(description = "Role, location, seniority, remote preference") String query) {
        return jobs.search(query);
    }

    @Tool(description = "Save a job from its posting URL: reads the description and scores it against the profile.")
    public JobSummary addJob(String url) { return JobSummary.of(jobs.add(url, null)); }

    @Tool(description = "List saved jobs with match score, status and any questions still open.")
    public List<JobSummary> listJobs() { return store.jobs().stream().map(JobSummary::of).toList(); }

    @Tool(description = "Write a version of the user's resume and a cover letter for one saved job, as PDFs.")
    public TailorResult tailorResume(String jobId) {
        var resume = jobs.tailor(jobId).resume;
        return new TailorResult(resume.headline(), resume.changes(), resume.removedByFactCheck());
    }

    /** The user reads the PDF; the agent only needs to know what changed. */
    public record TailorResult(String headline, List<String> changes, List<String> removedByFactCheck) {}

    @Tool(description = "Open the application in the user's browser and fill it in, resume attached. Needs a tailored "
            + "resume. Runs in the background and stops before Submit, which only the user presses.")
    public JobSummary fillApplication(String jobId) { return JobSummary.of(filler.start(jobId)); }
}
