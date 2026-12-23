package com.jobagent;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.stereotype.Component;

/** Estimates what each kind of step costs, from the token counts the API returns and list prices. */
@Component
public class CostLog {
    private static final Logger log = LoggerFactory.getLogger(CostLog.class);
    /** US dollars per million tokens. Cache writes cost 1.25 times the input price. */
    record Price(double input, double output, double cacheRead) {}
    private static final Map<String, Price> PRICES = Map.of(
            "claude-opus-5-6", new Price(4, 20, 0.20),
            "claude-sonnet-5-6", new Price(2, 10, 0.10),
            "claude-haiku-5-5", new Price(0.10, 0.50, 0.01));

    public record Costs(Map<String, Double> byDay, Map<String, Double> byStep) {}

    private final Store store;

    public CostLog(Store store) { this.store = store; }

    void add(String step, String model, Usage usage) {
        if (usage == null) return;
        long read = value(usage.getCacheReadInputTokens()), write = value(usage.getCacheWriteInputTokens());
        // Spring AI includes cached tokens in the prompt count, and they are priced separately here.
        long input = Math.max(0, value(usage.getPromptTokens()) - read - write), output = value(usage.getCompletionTokens());
        Price p = PRICES.get(model);
        log.info("{} ({}) used {} input, {} cached, {} cache write and {} output tokens", step, model, input, read, write, output);
        if (p == null) return; // no price on file for a model you chose yourself
        store.addCost(LocalDate.now().toString(), step, dollars(p, input, read, write, output));
    }

    private static double dollars(Price p, long input, long read, long write, long output) {
        return (input * p.input() + write * p.input() * 1.25 + read * p.cacheRead() + output * p.output()) / 1e6;
    }

    static Costs plus(Costs old, String day, String step, double cost) {
        var days = new LinkedHashMap<>(old.byDay());
        var steps = new LinkedHashMap<>(old.byStep());
        days.merge(day, cost, Double::sum);
        steps.merge(step, cost, Double::sum);
        return new Costs(days, steps);
    }

    private static long value(Number n) { return n == null ? 0 : n.longValue(); }
}
