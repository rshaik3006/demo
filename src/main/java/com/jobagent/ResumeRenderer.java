package com.jobagent;

import com.jobagent.Model.*;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Single-column PDFs with real text, which applicant tracking systems can parse. */
@Component
public class ResumeRenderer {
    static final String RESUME = "resume.pdf";
    static final String LETTER = "cover-letter.pdf";
    private static final String CSS = """
            <style>body{font:10.5pt/1.4 Arial,'Liberation Sans',sans-serif;color:#111;margin:0}
            h1{font-size:20pt;margin:0}h2{font-size:11.5pt;margin:14pt 0 4pt;border-bottom:1px solid #999}
            h3{font-size:10.5pt;margin:8pt 0 2pt;break-after:avoid}p{margin:3pt 0}ul{margin:2pt 0;padding:0;list-style:none}
            li{margin:1.5pt 0;padding-left:11pt;text-indent:-11pt;break-inside:avoid}li:before{content:"\\2022\\00a0\\00a0"}.meta{color:#444}.letter p{margin:0 0 9pt}</style>""";

    private final BrowserService browser;

    public ResumeRenderer(BrowserService browser) { this.browser = browser; }

    void render(Profile p, TailoredResume r, JobAnalysis job, Path dir) {
        browser.printPdf(resumeHtml(p, r), dir.resolve(RESUME));
        if (!r.coverLetter().isBlank()) {
            String body = r.coverLetter().strip().lines().filter(l -> !l.isBlank()).map(l -> "<p>" + e(l) + "</p>")
                    .collect(Collectors.joining());
            browser.printPdf(page(p.fullName() + " - Cover Letter", "<div class=letter><h1>" + e(p.fullName()) + "</h1><p class=meta>" + contact(p)
                    + "</p><p><b>" + e(join(" - ", job.title(), job.company())) + "</b></p>" + body + "<p>"
                    + e(p.fullName()) + "</p></div>"), dir.resolve(LETTER));
        } else {
            dir.resolve(LETTER).toFile().delete(); // never attach a letter from an earlier version
        }
    }

    static String resumeHtml(Profile p, TailoredResume r) {
        var h = new StringBuilder("<h1>" + e(p.fullName()) + "</h1><p><b>" + e(r.headline()) + "</b></p><p class=meta>"
                + contact(p) + "</p>");
        if (!r.summary().isBlank()) h.append("<h2>Professional Summary</h2><p>").append(e(r.summary())).append("</p>");
        if (!r.skills().isEmpty()) {
            h.append("<h2>Skills</h2>");
            r.skills().forEach(g -> h.append("<p><b>").append(e(g.category())).append(":</b> ")
                    .append(e(String.join(", ", g.items()))).append("</p>"));
        }
        if (!r.experience().isEmpty()) {
            h.append("<h2>Work Experience</h2>");
            for (var x : r.experience()) {
                h.append("<h3>").append(e(x.title())).append("</h3><p class=meta>")
                        .append(e(join(" | ", x.company(), x.location(), join(" - ", x.startDate(), x.endDate())))).append("</p>")
                        .append(list(x.bullets()));
            }
        }
        if (!r.projects().isEmpty()) {
            h.append("<h2>Projects</h2>");
            r.projects().forEach(x -> h.append("<h3>").append(e(x.name())).append("</h3><p>").append(e(x.description()))
                    .append("</p><p class=meta>").append(e(String.join(", ", x.technologies()))).append("</p>"));
        }
        if (!p.education().isEmpty()) {
            h.append("<h2>Education</h2>");
            p.education().forEach(x -> h.append("<p><b>").append(e(x.degree())).append("</b></p><p>")
                    .append(e(join(" | ", x.institution(), x.dates()))).append("</p>"));
        }
        if (!p.certifications().isEmpty()) h.append("<h2>Certifications</h2>").append(list(p.certifications()));
        return page(p.fullName() + " - Resume", h.toString());
    }

    private static String page(String title, String body) {
        return "<!DOCTYPE html><html lang=en><head><meta charset=utf-8><title>" + e(title) + "</title>" + CSS + "</head><body>" + body
                + "</body></html>";
    }

    private static String contact(Profile p) {
        var links = p.links().stream().map(Link::url);
        return e(join(" | ", Stream.concat(Stream.of(p.email(), p.phone(), p.location()), links)
                .toArray(String[]::new)));
    }

    private static String list(List<String> items) {
        return items.isEmpty() ? "" : items.stream().map(i -> "<li>" + e(i) + "</li>")
                .collect(Collectors.joining("", "<ul>", "</ul>"));
    }

    private static String join(String sep, String... parts) {
        return Stream.of(parts).filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(sep));
    }

    private static String e(String s) { return HtmlUtils.htmlEscape(s == null ? "" : s, "UTF-8"); }
}
