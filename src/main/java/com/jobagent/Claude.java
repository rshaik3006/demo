package com.jobagent;

import com.anthropic.models.messages.OutputConfig;
import java.util.List;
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

    public Claude(ChatClient.Builder builder, Settings settings, JsonMapper json) {
        this.json = json;
        this.client = builder.build();
        this.settings = settings;
    }

    /** Asks for JSON that the API constrains to the schema of {@code type}. */
    public <T> T structured(String system, String user, Class<T> type) {
        var converter = new BeanOutputConverter<>(type);
        var options = options().outputSchema(schemaFor(converter));
        var response = client.prompt().system(system).messages(new UserMessage(user)).options(options)
                .call().chatResponse();
        // A refused, cut-off or schema-failed reply can still hold text, so check before parsing.
        return converter.convert(text(response, false));
    }

    /** One turn of the agent: Spring AI runs the tool loop until Claude has a final answer. */
    public String agentTurn(String system, List<Message> history, Object tools) {
        return text(client.prompt().system(system).messages(history).tools(tools).options(options())
                .call().chatResponse(), false);
    }

    public String searchWeb(String system, String user, List<String> domains) {
        var search = AnthropicWebSearchTool.builder().allowedDomains(domains).maxUses(6).build();
        return text(client.prompt().system(system).messages(new UserMessage(user))
                .options(options().webSearchTool(search)).call().chatResponse(), true);
    }

    /** Drops the OpenAPI number formats (int32, int64) that Spring AI adds; they are not standard JSON Schema. */
    private String schemaFor(BeanOutputConverter<?> converter) {
        var schema = json.readTree(converter.getJsonSchema());
        for (var node : schema.findParents("format")) {
            if (node.get("format").asString("").startsWith("int")) ((ObjectNode) node).remove("format");
        }
        return json.writeValueAsString(schema);
    }

    private AnthropicChatOptions.Builder options() {
        return AnthropicChatOptions.builder().model(settings.model()).maxTokens(settings.maxTokens())
                .thinkingAdaptive().effort(OutputConfig.Effort.of(settings.effort()));
    }

    private static String text(ChatResponse response, boolean allowPaused) {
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
