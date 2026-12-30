package org.tavall.ai.core.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.tavall.ai.core.audit.AIFunctionAuditLogger;
import org.tavall.ai.core.schema.AIFunctionSchemaGenerator;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ForgeAuditTest {
    @Test
    void retainsByteCountsAndPolicyForRealAuditSinks() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        List<String> events = new ArrayList<>();
        AIFunctionAuditLogger audit = new AIFunctionAuditLogger() {
            public void onInvocationStart(String name, int bytes) { events.add("start " + bytes); }
            public void onInvocationSuccess(String name, int bytes) { events.add("success " + bytes); }
            public void onInvocationFailure(String name, int bytes, Throwable error) { events.add("failure " + bytes); }
        };
        AIFunctionCatalog catalog = new AIFunctionCatalog(mapper, new AIFunctionSchemaGenerator(mapper), ctx -> {
            events.add("check " + ctx.getFunctionName());
            if (ctx.getArguments().get("p0").asInt() < 0) throw new IllegalStateException("denied");
        }, audit);
        new ForgeBindingGenerator(Math.class, "java.base", "25")
                .registerPure(catalog, "java.lang.Math#abs(int)", "absolute", "Absolute value");
        var view = new AIFunctionCatalogView(catalog, f -> true);
        for (int number : new int[]{18, -5}) {
            var args = mapper.createObjectNode().put("p0", number);
            int size = mapper.writeValueAsBytes(args).length;
            assertThat(view.invokeResult("absolute", args).isSuccess()).isEqualTo(number >= 0);
            assertThat(events).containsExactly("start " + size, "check absolute",
                    (number >= 0 ? "success " : "failure ") + size);
            events.clear();
        }
    }
}
