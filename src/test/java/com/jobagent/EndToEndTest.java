package com.jobagent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobagent.Model.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real app and a real browser against a stub of the Claude API and a two-page application form. */
@SpringBootTest(properties = {"spring.ai.anthropic.api-key=test", "jobagent.browser.headless=true",
        "jobagent.model=claude-opus-5-6", "jobagent.light-model=claude-haiku-5-5",
        "jobagent.allow-private-urls=true"})
class EndToEndTest {
    @TempDir static Path data;
    static final JsonMapper JSON = new JsonMapper();
    static final List<JsonNode> requests = Collections.synchronizedList(new ArrayList<>());
    static final AtomicInteger submissions = new AtomicInteger();
    static HttpServer server;
    static String base;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/v1/messages", x -> {
            var request = JSON.readTree(x.getRequestBody().readAllBytes());
            requests.add(request);
            reply(x, "application/json", JSON.writeValueAsString(claude(request)));
        });
        server.createContext("/job", x -> reply(x, "text/html",
                new String(EndToEndTest.class.getResourceAsStream("/form.html").readAllBytes(), StandardCharsets.UTF_8)));
        server.createContext("/submitted", x -> { submissions.incrementAndGet(); reply(x, "text/html", "sent"); });
        server.start();
        r.add("spring.ai.anthropic.base-url", () -> base);
        r.add("jobagent.data-dir", () -> data.toString());
    }

    @AfterAll static void stop() { server.stop(0); }

    static void reply(com.sun.net.httpserver.HttpExchange x, String type, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", type);
        x.sendResponseHeaders(200, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    static Map<String, Object> message(String stop, Object... content) {
        return Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "claude-opus-5-6",
                "content", List.of(content), "stop_reason", stop, "usage", Map.of("input_tokens", 1, "output_tokens", 1));
    }

    /** Answers like Claude would, including a dishonest draft that the fact check has to catch. */
    static Object claude(JsonNode request) {
        String all = request.toString();
        String schema = request.path("output_config").path("format").toString();
        if (request.has("tools")) {
            return all.contains("tool_result")
                    ? message("end_turn", Map.of("type", "text", "text", "You have one job saved."))
                    : message("tool_use", Map.of("type", "tool_use", "id", "toolu_1", "name", "listJobs", "input", Map.of()));
        }
        Object value;
        if (schema.contains("matchScore")) {
            value = new JobAnalysis("Acme", "Backend Engineer", "Remote", "APIs", List.of("Java"),
                    List.of("Java", "Kafka", "Rust"), 80, List.of("Java"), List.of("Rust"),
                    "Umbrella Group", "Software", "",
                    WorkArrangement.REMOTE, Fit.YES, "Contract");
        } else if (schema.contains("coverLetter")) {
            value = new TailoredDraft("Backend Engineer", "Java engineer working with Kafka.",
                    List.of(new SkillGroup("Core", List.of("Kafka", "Java", "Rust"))),
                    List.of(new TailoredRole(0, List.of("Built payment APIs in Java", "Cut latency by 73%",
                            "Wrote services in Rust"))), List.of(), "I build payment APIs.", List.of("Led with Kafka"));
        } else if (schema.contains("fieldId")) {
            String prompt = request.path("messages").get(0).toString();
            value = new FillPlan(fields(prompt).stream().map(f -> {
                String l = f.label();
                if (l.startsWith("Full name")) return new FieldValue(f.id(), "Sam Lee", Source.PROFILE);
                if (l.startsWith("Email")) return new FieldValue(f.id(), "sam@example.com", Source.PROFILE);
                if (l.startsWith("Country")) return new FieldValue(f.id(), "Canada", Source.PROFILE);
                if (l.startsWith("Highest")) return new FieldValue(f.id(), f.options().get(f.options().size() - 1), Source.PROFILE);
                if (l.startsWith("Why")) return new FieldValue(f.id(), "I like payments.", Source.WRITTEN);
                if (l.startsWith("Do you require")) return new FieldValue(f.id(), "No",
                        prompt.contains("No sponsorship needed") ? Source.SAVED_ANSWER : Source.PROFILE);
                return new FieldValue(f.id(), "100000", Source.WRITTEN); // a guess at salary
            }).toList());
        } else {
            value = PROFILE;
        }
        return message("end_turn", Map.of("type", "text", "text", JSON.writeValueAsString(value)));
    }

    static List<FormField> fields(String promptJson) {
        String text = JSON.readTree(promptJson).findValuesAsString("text").stream().findFirst()
                .orElseGet(() -> JSON.readTree(promptJson).path("content").asString());
        String json = text.substring(text.indexOf("<fields>") + 8, text.indexOf("</fields>"));
        return List.of(JSON.readValue(json, FormField[].class));
    }

    static final Profile PROFILE = new Profile("Sam Lee", "sam@example.com", "555-0100", "Toronto", List.of(),
            "Engineer", "Engineer building payments.", List.of("Own payment APIs"),
            List.of(new SkillGroup("Backend", List.of("Java", "Kafka"))),
            List.of(new Experience("Globex", "Engineer", "Toronto", "2020", "Present", List.of("Built payment APIs")),
                    new Experience("Initech", "Developer", "Toronto", "2017", "2020", List.of("Maintained billing"))),
            List.of(new Education("U of T", "MSc", "2017")), List.of(), List.of());

    @Autowired ProfileService profiles;
    @Autowired JobService jobs;
    @Autowired ApplicationFiller filler;
    @Autowired ChatService chat;
    @Autowired Store store;
    @Autowired BrowserService browser;

    @Test
    void tailorsFillsAndStopsBeforeSubmit() throws Exception {
        profiles.importResume("cv.txt", "Sam Lee, engineer".getBytes());
        var job = jobs.add(base + "/job", null);
        assertThat(requests.get(requests.size() - 1).toString()).contains("Required country: Canada");
        assertThat(job.description).contains("Java, Kafka and Rust");

        job = jobs.tailor(job.id);
        assertThat(job.resume.skills().get(0).items()).containsExactly("Kafka", "Java");
        assertThat(job.resume.experience().get(0).bullets()).containsExactly("Built payment APIs in Java");
        assertThat(job.resume.experience().get(1).company()).isEqualTo("Initech");
        assertThat(job.resume.removedByFactCheck()).hasSize(3);
        try (var pdf = Loader.loadPDF(store.jobDir(job.id).resolve("resume.pdf").toFile())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Sam Lee", "Kafka, Java", "Initech")
                    .doesNotContain("Rust", "73%");
        }

        // Sponsorship has no saved answer yet, so the agent must leave it, stay on page 1 and ask.
        filler.start(job.id);
        job = finished(job.id);
        assertThat(job.status).as(job.message).isEqualTo(Status.NEEDS_ANSWERS);
        assertThat(job.openQuestions).containsExactly("Do you require visa sponsorship? *");
        assertThat(onPage(job, "document.getElementById('p2').hidden")).isEqualTo(true);

        store.saveAnswer("Do you now or in the future require visa sponsorship?", "No sponsorship needed");
        filler.start(job.id);
        job = finished(job.id);
        assertThat(job.status).as(job.message).isEqualTo(Status.READY_TO_SUBMIT);
        assertThat(onPage(job, "[n.value, em.value, c.value, cv.files[0].name, deg.dataset.chosen, why.value,"
                + "document.querySelector('[name=v]:checked').value].join('|')"))
                .isEqualTo("Sam Lee|sam@example.com|ca|resume.pdf|Master's|I like payments.|0");
        // Salary was a guess and the certification is the user's to make: both stay empty and are reported.
        assertThat(onPage(job, "sal.value + ok.checked")).isEqualTo("false");
        assertThat(job.openQuestions).containsExactlyInAnyOrder("Desired salary", "I certify that this is true");
        assertThat(submissions).hasValue(0);

        assertThat(store.costs().byStep()).containsKeys("Tailoring resumes", "Filling forms");

        // Growing the list later also blocks a job that is already saved, here through its parent company.
        store.saveExclusions(new Exclusions(List.of("Umbrella"), List.of()));
        String id = job.id;
        assertThatThrownBy(() -> filler.start(id)).hasMessageContaining("do-not-apply");
        assertThatThrownBy(() -> jobs.tailor(id)).hasMessageContaining("do-not-apply");
        assertThatThrownBy(() -> jobs.add(base + "/job", null)).hasMessageContaining("Umbrella");
        assertThat(store.jobs()).hasSize(1);

        assertThat(chat.send("What jobs do I have?")).isEqualTo("You have one job saved.");
        assertThat(requests.get(requests.size() - 1).toString()).contains("tool_result", "Acme");
        assertThat(requests.get(requests.size() - 1).path("messages").toString()).contains("cache_control");
        assertThat(requests).allSatisfy(r -> {
            // Only the resume itself gets the main model and the higher effort.
            assertThat(r.path("model").asString()).isEqualTo(
                    r.toString().contains("coverLetter: 150") ? "claude-opus-5-6" : "claude-haiku-5-5");
            assertThat(r.path("output_config").path("effort").asString())
                    .isEqualTo(r.toString().contains("coverLetter: 150") ? "medium" : "low");
            assertThat(r.has("temperature")).isFalse();
            assertThat(r.path("output_config").toString()).doesNotContain("int32");
        });
    }

    private Object onPage(Job job, String js) {
        return browser.call(() -> browser.pageFor(job.id, job.url).evaluate(js));
    }

    private Job finished(String id) throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            var job = store.job(id);
            if (job.status != Status.FILLING) return job;
            Thread.sleep(200);
        }
        throw new AssertionError("The fill did not finish");
    }
}
