package com.jobagent;

import com.jobagent.Model.Answer;
import com.jobagent.Model.Job;
import com.jobagent.Model.Profile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Plain JSON files under the data directory. */
@Component
public class Store {
    /** Asked by most applications and never guessed, so they are listed up front. */
    static final List<String> COMMON_QUESTIONS = List.of(
            "Are you legally authorized to work in the country of the job?",
            "Do you now or in the future require visa sponsorship?",
            "Desired salary", "Notice period / earliest start date", "Are you willing to relocate?",
            "Preferred work arrangement (remote / hybrid / on-site)", "How did you hear about this job?",
            "Gender (or: decline to answer)", "Race / ethnicity (or: decline to answer)",
            "Veteran status (or: decline to answer)", "Disability status (or: decline to answer)");

    private final Path dir;
    private final JsonMapper json;
    private final Preferences defaults;

    public Store(Settings settings, JsonMapper json) {
        this.dir = settings.dataDir().toAbsolutePath().normalize();
        this.json = json;
        this.defaults = settings.preferences();
    }

    public Path dir() { return dir; }

    public synchronized Optional<Profile> profile() {
        return read(dir.resolve("profile.json"), Profile.class);
    }

    public Profile requireProfile() {
        return profile().orElseThrow(() -> new IllegalStateException("No profile yet. Import your resume first."));
    }

    public synchronized void saveProfile(Profile profile) { write(dir.resolve("profile.json"), profile); }

    public synchronized List<Answer> answers() {
        var saved = read(dir.resolve("answers.json"), Answer[].class).map(List::of).orElse(List.of());
        var all = new ArrayList<>(saved);
        for (String q : COMMON_QUESTIONS) {
            if (saved.stream().noneMatch(a -> a.question().equals(q))) all.add(new Answer(q, ""));
        }
        return all;
    }

    public synchronized void saveAnswer(String question, String answer) {
        var all = new ArrayList<>(answers());
        all.removeIf(a -> a.question().equalsIgnoreCase(question.strip()));
        all.add(new Answer(question.strip(), answer.strip()));
        write(dir.resolve("answers.json"), all);
    }

    public synchronized Exclusions exclusions() {
        return read(dir.resolve("exclusions.json"), Exclusions.class)
                .orElseGet(() -> new Exclusions(List.of(), List.of()));
    }

    public synchronized void saveExclusions(Exclusions e) { write(dir.resolve("exclusions.json"), e); }

    public synchronized CostLog.Costs costs() {
        return read(dir.resolve("costs.json"), CostLog.Costs.class)
                .orElseGet(() -> new CostLog.Costs(Map.of(), Map.of()));
    }

    public synchronized void addCost(String day, String step, double cost) {
        write(dir.resolve("costs.json"), CostLog.plus(costs(), day, step, cost));
    }

    public synchronized Preferences preferences() {
        return read(dir.resolve("preferences.json"), Preferences.class).orElse(defaults);
    }

    public synchronized void savePreferences(Preferences p) { write(dir.resolve("preferences.json"), p); }

    /** Every rule a saved job must still meet before it is tailored or filled in. */
    public void checkAllowed(Job job) {
        var exclusions = exclusions();
        exclusions.check(exclusions.match(job.analysis));
        preferences().check(job);
    }

    public synchronized List<Job> jobs() {
        Path root = dir.resolve("jobs");
        if (!Files.isDirectory(root)) return List.of();
        try (var dirs = Files.list(root)) {
            return dirs.map(d -> read(d.resolve("job.json"), Job.class)).flatMap(Optional::stream)
                    .sorted(Comparator.comparing((Job j) -> j.createdAt).reversed()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized Job job(String id) {
        return read(jobDir(id).resolve("job.json"), Job.class)
                .orElseThrow(() -> new IllegalArgumentException("No job with id " + id));
    }

    public synchronized void saveJob(Job job) { write(jobDir(job.id).resolve("job.json"), job); }

    public Path jobDir(String id) {
        if (!id.matches("[a-z0-9-]{1,64}")) throw new IllegalArgumentException("Invalid job id");
        return dir.resolve("jobs").resolve(id);
    }

    private <T> Optional<T> read(Path file, Class<T> type) {
        return Files.exists(file) ? Optional.of(json.readValue(file.toFile(), type)) : Optional.empty();
    }

    private void write(Path file, Object value) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), value);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
