package com.jobagent;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.Margin;
import com.microsoft.playwright.options.WaitUntilState;
import jakarta.annotation.PreDestroy;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Owns the browser. Playwright objects belong to one thread, so all browser work runs on it. */
@Component
public class BrowserService {
    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> new Thread(r, "browser"));
    private final Settings settings;
    private final Path userData;
    private final Map<String, Page> pages = new HashMap<>();
    private Playwright playwright;
    private BrowserContext context;

    public BrowserService(Settings settings) {
        this.settings = settings;
        this.userData = settings.dataDir().toAbsolutePath().resolve("browser");
    }

    <T> T call(Supplier<T> work) {
        try {
            return thread.submit(work::get).get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        }
    }

    void submit(Runnable work) { thread.submit(work); }

    String readPage(String url) {
        checkUrl(url);
        return call(() -> {
            Page page = newPage();
            try {
                open(page, url);
                return page.locator("body").innerText();
            } finally {
                page.close();
            }
        });
    }

    void printPdf(String html, Path file) {
        call(() -> {
            // PDF printing needs a headless browser, separate from the one you see.
            var options = new BrowserType.LaunchOptions().setHeadless(true);
            if (hasExecutable()) options.setExecutablePath(Path.of(settings.browser().executablePath()));
            try (Browser printer = playwright().chromium().launch(options)) {
                Files.createDirectories(file.getParent());
                Page page = printer.newPage(new Browser.NewPageOptions().setJavaScriptEnabled(false));
                page.setContent(html);
                page.pdf(new Page.PdfOptions().setPath(file).setFormat("A4").setMargin(new Margin()
                        .setTop("15mm").setBottom("15mm").setLeft("16mm").setRight("16mm")));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return null;
        });
    }

    /** The tab for a job; it stays open for your review. Call on the browser thread. */
    Page pageFor(String jobId, String url) {
        Page page = pages.get(jobId);
        if (page != null && isAlive(page)) return page;
        checkUrl(url);
        page = newPage();
        pages.put(jobId, page);
        open(page, url);
        return page;
    }

    void replacePage(String jobId, Page page) { pages.put(jobId, page); }

    private static boolean isAlive(Page page) {
        try {
            page.evaluate("1"); // also notices a tab or window you closed by hand
            return true;
        } catch (PlaywrightException e) {
            return false;
        }
    }

    private Page newPage() {
        if (context != null) {
            try {
                return context.newPage();
            } catch (PlaywrightException e) {
                context = null; // the window was closed; open a new one
                pages.clear();
            }
        }
        var options = new BrowserType.LaunchPersistentContextOptions().setHeadless(settings.browser().headless());
        if (!settings.browser().headless()) options.setViewportSize(null);
        if (hasExecutable()) options.setExecutablePath(Path.of(settings.browser().executablePath()));
        context = playwright().chromium().launchPersistentContext(userData, options);
        return context.newPage();
    }

    static void open(Page page, String url) {
        page.navigate(url, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
        settle(page);
    }

    static void settle(Page page) {
        try {
            page.waitForLoadState(LoadState.NETWORKIDLE, new Page.WaitForLoadStateOptions().setTimeout(5000));
        } catch (TimeoutError ignored) {
            // Pages with constant background traffic never go idle; they are usable by now.
        }
    }

    private Playwright playwright() {
        if (playwright == null) playwright = Playwright.create();
        return playwright;
    }

    private boolean hasExecutable() {
        return settings.browser().executablePath() != null && !settings.browser().executablePath().isBlank();
    }

    /** The agent may only open public web pages, never your router or other local services. */
    private void checkUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                throw new IllegalArgumentException("A full http(s) job URL is needed.");
            }
            if (settings.allowPrivateUrls()) return;
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                boolean uniqueLocal = a.getAddress().length == 16 && (a.getAddress()[0] & 0xfe) == 0xfc;
                if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                        || uniqueLocal) {
                    throw new IllegalArgumentException("That address is on your own network, not a job site.");
                }
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Cannot find the site " + e.getMessage());
        }
    }

    @PreDestroy
    void close() {
        thread.submit(() -> {
            if (context != null) try { context.close(); } catch (PlaywrightException ignored) { }
            if (playwright != null) playwright.close();
        });
        thread.shutdown();
        try {
            thread.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
