package com.jobagent;

import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("jobagent")
public record Settings(Path dataDir, String model, String effort, int maxTokens, boolean allowPrivateUrls,
                       Browser browser, Search search) {
    public record Browser(boolean headless, String executablePath) {}
    public record Search(List<String> domains) {}
}
