package org.tavall.ai.agent.forge;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.tavall.ai.agent.AIAgentDefinition;
import org.tavall.ai.agent.AIAgentExecutionBudget;
import org.tavall.ai.agent.AIAgentExecutionStatus;
import org.tavall.ai.agent.AIAgentJob;
import org.tavall.ai.agent.AIAgentRuntime;
import org.tavall.ai.core.catalog.AIFunctionCatalog;
import org.tavall.ai.core.catalog.AIFunctionCatalogView;
import org.tavall.ai.core.catalog.ForgeBindingGenerator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Test-only host. The agent cannot change the library, policy or budget. */
public final class ForgeDemo {
    static final ObjectMapper JSON = new ObjectMapper();
    static final List<String> REVIEWED = List.of("normalizeSpace", "stripAccents", "reverse",
            "toRootLowerCase", "toRootUpperCase", "deleteWhitespace");
    static final List<ExampleAgent.Example> EXAMPLES = List.of(
            new ExampleAgent.Example("  Crème   BRÛLÉE  ", "creme brulee"),
            new ExampleAgent.Example("ÉMILIE\t  Noël", "emilie noel"));
    private final AIFunctionCatalog catalog = new AIFunctionCatalog(JSON);
    private final Set<String> allowed = REVIEWED.stream().map(name -> "text." + name).collect(Collectors.toSet());
    private final int discovered;

    ForgeDemo() {
        var generator = new ForgeBindingGenerator(StringUtils.class, "org.apache.commons:commons-lang3",
                StringUtils.class.getPackage().getImplementationVersion());
        discovered = generator.discover().size();
        for (String name : REVIEWED) {
            generator.registerPure(catalog, StringUtils.class.getName() + "#" + name + "(java.lang.String)",
                    "text." + name, "Reviewed StringUtils operation " + name);
        }
    }

    AIFunctionCatalogView scoped() {
        return new AIFunctionCatalogView(catalog, f -> allowed.contains(f.getName()));
    }

    record Run(TextMiniAPI plan, int discoveryCalls) {}

    Run learn(List<ExampleAgent.Example> examples, int budget) throws Exception {
        var provider = new ExampleAgent();
        var runtime = new AIAgentRuntime(catalog, (owner, role, job) -> scoped(), List.of(provider));
        var definition = new AIAgentDefinition("example-agent", "", "Find a transformation matching every pair",
                provider.providerId(), allowed);
        var job = new AIAgentJob("learn", JSON.writeValueAsString(examples), 0, Map.of());
        var result = runtime.execute(definition, job, new AIAgentExecutionBudget(Duration.ofSeconds(10), budget, 0));
        if (result.status() != AIAgentExecutionStatus.COMPLETED) throw new IllegalStateException(result.errorMessage());
        return new Run(JSON.readValue(JSON.writeValueAsBytes(result.output()), TextMiniAPI.class), result.toolCalls());
    }

    public static void main(String[] args) throws Exception {
        var demo = new ForgeDemo();
        var report = JSON.createObjectNode().put("eligible", demo.discovered);
        boolean replay = args.length > 0 && args[0].equals("--replay");
        boolean save = args.length > 0 && args[0].equals("--save");
        if ((replay || save) && args.length < 2) throw new IllegalArgumentException("A plan path is required");
        TextMiniAPI plan;
        if (replay) {
            Path path = Path.of(args[1]);
            try (var stream = Files.newInputStream(path)) {
                byte[] data = stream.readNBytes(8193);
                if (data.length > 8192) throw new IllegalArgumentException("Oversized plan");
                plan = JSON.readerFor(TextMiniAPI.class)
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .readValue(data);
            }
            report.put("searchCalls", 0);
        } else {
            var run = demo.learn(EXAMPLES, 256);
            plan = run.plan();
            report.set("examples", JSON.valueToTree(EXAMPLES));
            report.put("searchCalls", run.discoveryCalls());
        }
        int inputIndex = replay || save ? 2 : 0;
        var input = args.length > inputIndex ? args[inputIndex] : "  São   PAULO  ";
        var view = demo.scoped().withInvocationLimit(plan.steps().size());
        report.set("visible", JSON.valueToTree(view.getFunctionDefinitions().keySet()));
        report.set("miniAPI", JSON.valueToTree(plan));
        report.put("input", input).put("output", plan.execute(view, input)).put("executionCalls", view.invocationCount());
        if (save) Files.writeString(Path.of(args[1]), report.get("miniAPI").toPrettyString(), StandardOpenOption.CREATE_NEW);
        System.out.println(report.toPrettyString());
    }
}
