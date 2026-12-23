package com.jobagent;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.Model.*;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads the finished PDF back as an applicant tracking system would: as plain text, top to bottom. */
class AtsResumeTest {
    @TempDir Path dir;

    @Test
    void addsYourSkillsThatTheJobAsksForButNeverOthers() {
        var profile = new Profile("Sam", "", "", "", List.of(), "", "", List.of(),
                List.of(new SkillGroup("Data", List.of("Apache Kafka", "Redis"))), List.of(), List.of(), List.of(),
                List.of());
        var draft = new TailoredDraft("", "", List.of(), List.of(), List.of(), "", List.of());
        var result = new FactGuard("Apache Kafka, Redis", List.of("Kafka", "Rust")).check(draft, profile);
        assertThat(result.resume().skills()).containsExactly(new SkillGroup("Data", List.of("Apache Kafka")));
    }

    @Test
    void keepsRealNumbersAndCatchesInventedOnes() {
        var guard = new FactGuard("Led migration of 20+ websites since 2019, saving 15%", List.of());
        assertThat(guard.problems("Migrated 20+ websites and saved 15%")).isEmpty();
        assertThat(guard.problems("Migrated 201 websites, saved 5%, since 20")).hasSize(2);
    }

    @Test
    void pdfReadsBackCompleteAndInOrder() throws Exception {
        var bullet = "Designed efficient workflows & offline-first APIs in C#, Java and Node.js, cutting failures by 40%";
        var roles = List.of(
                new Experience("Globex", "Senior Software Engineer", "Toronto, ON", "Jan 2021", "Present",
                        List.of(bullet, bullet, bullet, bullet, bullet, bullet)),
                new Experience("Initech", "Software Engineer", "Montréal, QC", "Mar 2017", "Dec 2020",
                        List.of(bullet, bullet, bullet, bullet)),
                new Experience("Hooli", "Developer", "Ottawa, ON", "2014", "2017", List.of(bullet, bullet, bullet)));
        var skills = List.of(new SkillGroup("Languages", List.of("Java", "C#", "C++")),
                new SkillGroup("Frameworks", List.of("Spring Boot", "Kafka")));
        var profile = new Profile("Sam Lee", "sam.lee@example.com", "+1 416-555-0100", "Toronto, ON",
                List.of(new Link("LinkedIn", "https://www.linkedin.com/in/example")), "", "", List.of(), skills, roles,
                List.of(new Education("University of Toronto", "BSc Computer Science", "2014")),
                List.of("AWS Certified Developer"), List.of());
        var resume = new TailoredResume("Senior Java Engineer", "Engineer with a focus on payments.", skills, roles,
                List.of(new Project("Ledger", "Open source ledger.", List.of("Java"))), "Hello.", List.of(), List.of());
        var job = new JobAnalysis("Acme", "Java Engineer", "", "", List.of(), List.of(), 90, List.of(), List.of(), "",
                "", "", WorkArrangement.REMOTE, Fit.YES, "");
        var settings = new Settings(dir, "", "", "", "", 0, false,
                new Settings.Browser(true, System.getenv("JOBAGENT_CHROMIUM")), null, null);
        var browser = new BrowserService(settings);
        try {
            new ResumeRenderer(browser).render(profile, resume, job, dir);
        } finally {
            browser.close();
        }

        java.nio.file.Files.copy(dir.resolve("resume.pdf"), Path.of("target/ats.pdf"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try (var pdf = Loader.loadPDF(dir.resolve("resume.pdf").toFile())) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).containsSubsequence("Sam Lee", "sam.lee@example.com | +1 416-555-0100", "linkedin.com/in/example",
                    "Professional Summary", "Skills", "Java, C#, C++", "Work Experience", "Senior Software Engineer",
                    "Globex | Toronto, ON | Jan 2021 - Present", "\u2022", "efficient workflows & offline-first",
                    "Montréal", "Hooli", "Projects", "Education", "University of Toronto | 2014", "Certifications");
            assertThat(text.lines().filter(l -> l.startsWith("\u2022"))).hasSize(14);
            assertThat(text).doesNotContain("\ufffd", "\ufb01", "\ufb03"); // no broken characters or ligatures
            assertThat(pdf.getDocumentInformation().getTitle()).isEqualTo("Sam Lee - Resume");
        }
    }
}
