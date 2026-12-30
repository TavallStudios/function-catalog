package org.tavall.ai.agent.forge;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.tavall.ai.core.catalog.AIFunctionCatalogView;
import org.tavall.ai.core.catalog.CallableCapability;

import java.util.List;

/** Small example format. Each unary string step takes the preceding result as p0. */
record TextMiniAPI(String format, List<Step> steps) {
    static final String FORMAT = "forge.text/1";
    static final int MAX_STEPS = 3;

    TextMiniAPI {
        steps = List.copyOf(steps);
        if (!FORMAT.equals(format) || steps.isEmpty() || steps.size() > MAX_STEPS) {
            throw new IllegalArgumentException("Unsupported format or step count");
        }
    }

    record Step(String name, String source, String version, String symbol) {
        static Step from(CallableCapability capability) {
            return new Step(capability.name(), capability.source(), capability.version(), capability.symbol());
        }
    }

    static boolean supports(CallableCapability capability) {
        var properties = capability.inputSchema().path("properties");
        return capability.effect().equals("pure") && properties.size() == 1
                && properties.at("/p0/type").asText().equals("string")
                && capability.outputSchema().path("type").asText().equals("string");
    }

    String execute(AIFunctionCatalogView view, String input) {
        for (Step step : steps) {
            var current = view.describeCapability(step.name()).filter(TextMiniAPI::supports)
                    .orElseThrow(() -> new IllegalStateException("Unavailable step " + step.name()));
            if (!step.equals(Step.from(current))) throw new IllegalStateException("Stale binding " + step.name());
        }
        String value = input;
        for (Step step : steps) value = apply(view, step, value);
        return value;
    }

    static String apply(AIFunctionCatalogView view, Step step, String input) {
        if (input.length() > 4096) throw new IllegalArgumentException("Input is too large");
        var result = view.invokeResult(step.name(), JsonNodeFactory.instance.objectNode().put("p0", input));
        if (!result.isSuccess()) throw new IllegalStateException(result.getErrorCode());
        var payload = result.getPayload();
        if (!payload.isTextual() || payload.textValue().length() > 4096) {
            throw new IllegalStateException("Expected bounded text");
        }
        return payload.textValue();
    }
}
