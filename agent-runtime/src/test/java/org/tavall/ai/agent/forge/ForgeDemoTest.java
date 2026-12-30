package org.tavall.ai.agent.forge;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ForgeDemoTest {
    private final ForgeDemo host = new ForgeDemo();

    @Test
    void synthesizesThenReusesThePlanWithANewCatalog() throws Exception {
        var run = host.learn(ForgeDemo.EXAMPLES, 256);
        assertThat(run.discoveryCalls()).isBetween(1, 256);
        var fresh = new ForgeDemo().scoped().withInvocationLimit(3);
        assertThat(run.plan().execute(fresh, "  São   PAULO  ")).isEqualTo("sao paulo");
        assertThat(fresh.invocationCount()).isEqualTo(3);
        assertThatThrownBy(() -> run.plan().execute(fresh, "other")).hasMessage("invocation_budget_exceeded");
    }

    @Test
    void differentExamplesChooseADifferentPlan() throws Exception {
        var run = host.learn(List.of(new ExampleAgent.Example("aBc", "cBa")), 32);
        assertThat(run.plan().steps()).extracting(TextMiniAPI.Step::name).containsExactly("text.reverse");
        assertThat(run.plan().execute(host.scoped(), "stressed")).isEqualTo("desserts");
    }

    @Test
    void validatesAllStepsBeforeInvokingAny() throws Exception {
        var plan = host.learn(ForgeDemo.EXAMPLES, 256).plan();
        var view = host.scoped();
        var last = plan.steps().getLast();
        var limited = view.narrow(f -> !last.name().equals(f.getName()));
        assertThatThrownBy(() -> plan.execute(limited, "Hello")).hasMessageStartingWith("Unavailable step");
        var changed = new ArrayList<>(plan.steps());
        changed.set(changed.size() - 1, new TextMiniAPI.Step(last.name(), last.source(), "older", last.symbol()));
        assertThatThrownBy(() -> new TextMiniAPI(plan.format(), changed).execute(view, "Hello"))
                .hasMessageStartingWith("Stale binding");
        view.revoke();
        assertThatThrownBy(() -> plan.execute(view, "Hello")).hasMessageStartingWith("Unavailable step");
        assertThat(view.invocationCount()).isZero();
    }

    @Test
    void searchCannotGrantItselfMoreCalls() {
        assertThatThrownBy(() -> host.learn(ForgeDemo.EXAMPLES, 1)).hasMessage("invocation_budget_exceeded");
    }
}
