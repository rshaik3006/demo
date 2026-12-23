package com.jobagent;

import com.anthropic.models.messages.OutputConfig;
import java.util.List;
import org.springframework.ai.anthropic.AnthropicCacheOptions;
import org.springframework.ai.anthropic.AnthropicCacheStrategy;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.anthropic.AnthropicWebSearchTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The one place that calls the Claude API, through Spring AI's ChatClient. */
@Component
public class Claude {
    private final ChatClient client;
    private final Settings settings;
    private final JsonMapper json;
    private final CostLog costs;

    public Claude(ChatClient.Builder builder, Settings settings, JsonMapper json, CostLog costs) {
        this.costs = costs;
        this.json = json;
        this.client = builder.build();
        this.settings = settings;
    }

    /** Writing your resume gets the main effort setting; the simpler steps use the lighter, cheaper one. */
    public enum Step {
        PROFILE("Profile updates", true), MATCH("Checking jobs", true), TAILOR("Tailoring resumes", false),
        FORM("Filling forms", true), SEARCH("Job search", true), CHAT("Chat", true);

        final String label;
        final boolean light;

        Step(String label, boolean light) {
            this.label = label;
            this.light = light;
        }
    }

    /** Asks for JSON that the API constrains to the schema of {@code type}. */
    public <T> T structured(Step step, String system, String user, Class<T> type) {
        var converter = new BeanOutputConverter<>(type);
        var options = options(step).outputSchema(schemaFor(converter));
        var response = client.prompt().system(system).messages(new UserMessage(user)).options(options)
                .call().chatResponse();
        // A refused, cut-off or schema-failed reply can still hold text, so check before parsing.
        return converter.convert(text(step, response, false));
    }

    /** One turn of the agent: Spring AI runs the tool loop until Claude has a final answer. */
    public String agentTurn(String system, List<Message> history, Object tools) {
        // Each tool call re-sends the conversation so far; caching makes the repeated part about 95% cheaper.
        var cached = options(Step.CHAT).cacheOptions(AnthropicCacheOptions.builder()
                .strategy(AnthropicCacheStrategy.CONVERSATION_HISTORY).build());
        return text(Step.CHAT, client.prompt().system(system).messages(history).tools(tools).options(cached)
                .call().chatResponse(), false);
    }

    public String searchWeb(String system, String user, List<String> domains) {
        var search = AnthropicWebSearchTool.builder().allowedDomains(domains).maxUses(3).build();
        return text(Step.SEARCH, client.prompt().system(system).messages(new UserMessage(user))
                .options(options(Step.SEARCH).webSearchTool(search)).call().chatResponse(), true);
    }

    /** Drops the OpenAPI number formats (int32, int64) that Spring AI adds; they are not standard JSON Schema. */
    private String schemaFor(BeanOutputConverter<?> converter) {
        var schema = json.readTree(converter.getJsonSchema());
        for (var node : schema.findParents("format")) {
            if (node.get("format").asString("").startsWith("int")) ((ObjectNode) node).remove("format");
        }
        return json.writeValueAsString(schema);
    }

    private String modelFor(Step step) { return step.light ? settings.lightModel() : settings.model(); }

    private AnthropicChatOptions.Builder options(Step step) {
        return AnthropicChatOptions.builder().model(modelFor(step)).maxTokens(settings.maxTokens())
                .thinkingAdaptive().effort(OutputConfig.Effort.of(step.light ? settings.lightEffort() : settings.effort()));
    }

    private String text(Step step, ChatResponse response, boolean allowPaused) {
        if (response != null) costs.add(step.label, modelFor(step), response.getMetadata().getUsage());
        if (response == null || response.getResults().isEmpty()) {
            throw new IllegalStateException("Claude returned no answer. Please try again.");
        }
        String reason = String.valueOf(response.getResults().get(response.getResults().size() - 1).getMetadata().getFinishReason());
        boolean finished = reason.equals("end_turn") || allowPaused && reason.equals("pause_turn");
        if (!finished) {
            throw new IllegalStateException(switch (reason) {
                case "max_tokens" -> "Claude's answer was cut off. Raise jobagent.max-tokens and try again.";
                case "refusal" -> "Claude declined this request.";
                default -> "Claude stopped early (" + reason + "). Please try again.";
            });
        }
        var sb = new StringBuilder();
        response.getResults().forEach(g -> {
            if (g.getOutput().getText() != null) sb.append(g.getOutput().getText());
        });
        return sb.toString();
    }
}
