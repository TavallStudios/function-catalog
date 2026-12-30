package org.tavall.ai.agent.forge;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.tavall.ai.agent.AIAgentExecutionRequest;
import org.tavall.ai.agent.AIAgentExecutionResult;
import org.tavall.ai.agent.AIAgentExecutionStatus;
import org.tavall.ai.agent.AIAgentProvider;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/** Deterministic synthesis by example. Only sees the request's scoped functions and examples. */
final class ExampleAgent implements AIAgentProvider {
    private static final ObjectMapper JSON = new ObjectMapper();

    record Example(String input, String expected) {}
    private record Candidate(List<String> values, List<TextMiniAPI.Step> steps) {}

    @Override public String providerId() { return "forge-example-search"; }

    @Override public AIAgentExecutionResult execute(AIAgentExecutionRequest request) throws Exception {
        var view = request.functionView();
        var examples = List.of(JSON.readValue(request.job().task(), Example[].class));
        if (examples.isEmpty() || examples.size() > 8) throw new IllegalArgumentException("Provide 1 to 8 examples");
        var functions = view.getFunctionDefinitions().keySet().stream().sorted()
                .map(view::describeCapability).flatMap(Optional::stream)
                .filter(TextMiniAPI::supports).map(TextMiniAPI.Step::from).toList();
        var inputs = examples.stream().map(Example::input).toList();
        var target = examples.stream().map(Example::expected).toList();
        var queue = new ArrayDeque<Candidate>();
        var seen = new HashSet<List<String>>();
        queue.add(new Candidate(inputs, List.of()));
        seen.add(inputs);
        while (!queue.isEmpty()) {
            var candidate = queue.remove();
            for (var step : functions) {
                var values = candidate.values().stream().map(x -> TextMiniAPI.apply(view, step, x)).toList();
                var path = new ArrayList<>(candidate.steps());
                path.add(step);
                if (values.equals(target)) {
                    var plan = new TextMiniAPI(TextMiniAPI.FORMAT, path);
                    return new AIAgentExecutionResult(AIAgentExecutionStatus.COMPLETED, JSON.valueToTree(plan),
                            view.invocationCount(), 0, "");
                }
                if (path.size() < TextMiniAPI.MAX_STEPS && seen.add(values)) queue.add(new Candidate(values, path));
            }
        }
        throw new IllegalStateException("No matching plan within the search bound");
    }
}
