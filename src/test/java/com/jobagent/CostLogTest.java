package com.jobagent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.metadata.DefaultUsage;
import tools.jackson.databind.json.JsonMapper;

class CostLogTest {
    @Test
    void pricesCachedTokensOnce(@TempDir Path dir) {
        var store = new Store(new Settings(dir, "", "", "", "", 0, false, null, null, null), new JsonMapper());
        // 1M prompt tokens, of which 600k were read from the cache and 200k written to it, and 100k output.
        new CostLog(store).add("Chat", "claude-opus-5-6",
                new DefaultUsage(1_000_000, 100_000, 1_100_000, null, 600_000L, 200_000L));
        // 0.2 x $4 + 0.2 x $5 + 0.6 x $0.20 + 0.1 x $20
        assertThat(store.costs().byStep().get("Chat")).isCloseTo(3.92, within(0.0001));
    }
}
