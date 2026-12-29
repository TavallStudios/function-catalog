package org.tavall.ai.core.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ForgeTextBindingTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final AIFunctionCatalog catalog = new AIFunctionCatalog(mapper);
    private final AIFunctionCatalogView view = new AIFunctionCatalogView(catalog, ignored -> true);
    private final ObjectNode args = mapper.createObjectNode().put("p0", "é");

    private CallableCapability descriptor(String effect) throws Exception {
        ObjectNode input = (ObjectNode) mapper.readTree("""
                {"type":"object","properties":{"p0":{"type":"string"}},"required":["p0"],"additionalProperties":false}
                """);
        return new CallableCapability("example.echo", "Echo text", "test", "1", "echo", "python", effect,
                input, mapper.createObjectNode().put("type", "string"));
    }

    @Test
    void requiresReviewedContractAndBindingBeforePublication() throws Exception {
        var valid = descriptor("pure");
        var altered = mapper.valueToTree(valid);
        ((ObjectNode) altered.path("inputSchema")).put("additionalProperties", true);
        var mismatch = mapper.treeToValue(altered, CallableCapability.class);
        assertThatThrownBy(() -> catalog.registerTextBinding(valid, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> catalog.registerTextBinding(mismatch, s -> s)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> catalog.registerTextBinding(descriptor("write"), s -> s))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(view.getFunctionDefinitions()).isEmpty();
        catalog.registerTextBinding(valid, s -> s);
        assertThatThrownBy(() -> catalog.registerTextBinding(valid, s -> "changed"))
                .isInstanceOf(IllegalStateException.class);
        valid.inputSchema().removeAll();
        assertThat(view.describeCapability(valid.name())).contains(descriptor("pure"));
        assertThat(view.invokeResult(valid.name(), args).getPayload().textValue()).isEqualTo("é");
    }

    @Test
    void deniedInvalidOverBudgetAndRevokedCallsCannotReachTheBinding() throws Exception {
        var calls = new AtomicInteger();
        var valid = descriptor("pure");
        catalog.registerTextBinding(valid, s -> {
            calls.incrementAndGet();
            return s;
        });
        var hidden = view.narrow(ignored -> false);
        assertThat(hidden.describeCapability(valid.name())).isEmpty();
        assertThat(hidden.invokeResult(valid.name(), args).getErrorCode()).isEqualTo("scope_denied");
        for (var bad : new ObjectNode[]{mapper.createObjectNode(), args.deepCopy().put("p0", 1),
                args.deepCopy().putNull("p0"), args.deepCopy().put("extra", "x")}) {
            assertThat(view.invokeResult(valid.name(), bad).getErrorCode()).isEqualTo("invalid_arguments");
        }
        assertThat(calls.get()).isZero();
        var limited = view.withInvocationLimit(1);
        assertThat(limited.invokeResult(valid.name(), args).isSuccess()).isTrue();
        assertThat(limited.invokeResult(valid.name(), args).isSuccess()).isFalse();
        view.revoke();
        assertThat(view.invokeResult(valid.name(), args).isSuccess()).isFalse();
        assertThat(calls.get()).isOne();
    }

    @Test
    void reportsProviderFailure() throws Exception {
        var valid = descriptor("pure");
        catalog.registerTextBinding(valid, s -> { throw new java.io.IOException("offline"); });
        assertThat(view.invokeResult(valid.name(), args).getErrorCode()).isEqualTo("invocation_error");
    }
}
