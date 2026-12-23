package com.jobagent;

import com.jobagent.Model.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ApiController {
    private static final Logger log = LoggerFactory.getLogger(ApiController.class);

    private final Store store;
    private final ProfileService profiles;
    private final JobService jobs;
    private final ApplicationFiller filler;
    private final ChatService chat;

    public ApiController(Store store, ProfileService profiles, JobService jobs, ApplicationFiller filler,
                         ChatService chat) {
        this.store = store;
        this.profiles = profiles;
        this.jobs = jobs;
        this.filler = filler;
        this.chat = chat;
    }

    public record Text(String text) {}
    public record NewJob(String url, String description) {}

    @GetMapping("/profile")
    ResponseEntity<Profile> profile() {
        return store.profile().map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PutMapping("/profile")
    void saveProfile(@RequestBody Profile profile) { store.saveProfile(profile); }

    @PostMapping("/profile/resume")
    Profile importResume(@RequestParam("file") MultipartFile file) throws IOException {
        return profiles.importResume(file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/profile/notes")
    Profile learn(@RequestBody Text notes) { return profiles.learn(notes.text()); }

    @GetMapping("/answers")
    List<Answer> answers() { return store.answers(); }

    @PostMapping("/answers")
    void saveAnswer(@RequestBody Answer a) { store.saveAnswer(a.question(), a.answer()); }

    @GetMapping("/exclusions")
    Exclusions exclusions() { return store.exclusions(); }

    @PutMapping("/exclusions")
    void saveExclusions(@RequestBody Exclusions exclusions) { store.saveExclusions(exclusions); }

    @GetMapping("/costs")
    CostLog.Costs costs() { return store.costs(); }

    @GetMapping("/preferences")
    Preferences preferences() { return store.preferences(); }

    @PutMapping("/preferences")
    void savePreferences(@RequestBody Preferences preferences) { store.savePreferences(preferences); }

    @PostMapping("/chat")
    Text chat(@RequestBody Text message) { return new Text(chat.send(message.text())); }

    @GetMapping("/jobs")
    List<Job> jobs() { return store.jobs(); }

    @PostMapping("/jobs")
    Job addJob(@RequestBody NewJob job) { return jobs.add(job.url(), job.description()); }

    @PostMapping("/jobs/{id}/tailor")
    Job tailor(@PathVariable String id) { return jobs.tailor(id); }

    @PostMapping("/jobs/{id}/fill")
    Job fill(@PathVariable String id) { return filler.start(id); }

    @PostMapping("/jobs/{id}/submitted")
    Job submitted(@PathVariable String id) {
        var job = store.job(id);
        job.status = Status.SUBMITTED;
        job.message = "You submitted this application.";
        store.saveJob(job);
        return job;
    }

    @GetMapping("/jobs/{id}/{file:resume|cover-letter}.pdf")
    ResponseEntity<Resource> pdf(@PathVariable String id, @PathVariable String file) {
        Path path = store.jobDir(id).resolve(file + ".pdf");
        if (!Files.exists(path)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).body(new FileSystemResource(path));
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    ResponseEntity<Map<String, String>> problem(RuntimeException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(com.anthropic.errors.UnauthorizedException.class)
    ResponseEntity<Map<String, String>> badKey(RuntimeException e) {
        return ResponseEntity.status(502).body(Map.of("error",
                "The Claude API rejected the key. Correct it in the .env file (or ANTHROPIC_API_KEY) and restart."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> unexpected(Exception e) {
        log.error("Request failed", e);
        return ResponseEntity.status(500).body(Map.of("error", "Something went wrong: " + e.getMessage()));
    }
}
