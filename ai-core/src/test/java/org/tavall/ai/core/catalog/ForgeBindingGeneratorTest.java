package org.tavall.ai.core.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class ForgeBindingGeneratorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final AIFunctionCatalog catalog = new AIFunctionCatalog(mapper);
    private final AIFunctionCatalogView view = new AIFunctionCatalogView(catalog, ignored -> true);
    private final ForgeBindingGenerator forge = new ForgeBindingGenerator(Math.class, "java.base", "25");

    @Test
    void discoversWithoutPublishingAndRejectsUnsupportedOverloads() {
        assertThat(forge.discover()).contains("java.lang.Math#max(int,int)")
                .doesNotContain("java.lang.Math#max(long,long)").isSorted();
        assertThat(view.getFunctionDefinitions()).isEmpty();
        assertThatThrownBy(() -> forge.registerPure(catalog, "java.lang.Math#max", "maximum", "Max"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(view.describeCapability("maximum")).isEmpty();
    }

    @Test
    void generatesScopedPortableContractsAndRejectsCoercion() throws Exception {
        forge.registerPure(catalog, "java.lang.Math#max(int,int)", "maximum", "Max");
        CallableCapability descriptor = view.describeCapability("maximum").orElseThrow();
        assertThat(descriptor.outputSchema().path("maximum").asInt()).isEqualTo(Integer.MAX_VALUE);
        assertThat(descriptor.inputSchema().at("/properties/p1/type").asText()).isEqualTo("integer");
        descriptor.inputSchema().removeAll();
        assertThat(descriptor.inputSchema()).isEqualTo(view.getFunctionDefinitions().get("maximum").getCanonicalParametersSchema());
        String json = mapper.writeValueAsString(descriptor);
        assertThat(mapper.readValue(json, CallableCapability.class)).isEqualTo(descriptor);
        assertThat(view.invokeResult("maximum", mapper.readTree("{\"p0\":3,\"p1\":7}")).getPayload().intValue()).isEqualTo(7);
        for (String bad : new String[]{"{\"p0\":3}", "{\"p0\":1,\"p1\":2,\"x\":1}", "{\"p0\":\"9\",\"p1\":1}",
                "{\"p0\":null,\"p1\":1}", "{\"p0\":1.2,\"p1\":1}", "{\"p0\":2147483648,\"p1\":1}"}) {
            assertThat(view.invokeResult("maximum", mapper.readTree(bad)).getErrorCode()).isEqualTo("invalid_arguments");
        }
        assertThatThrownBy(() -> forge.registerPure(catalog, "java.lang.Math#min(int,int)", "maximum", "Min"))
                .isInstanceOf(IllegalStateException.class);
        var hidden = view.narrow(ignored -> false);
        assertThat(hidden.describeCapability("maximum")).isEmpty();
        assertThat(hidden.invokeResult("maximum", null).getErrorCode()).isEqualTo("scope_denied");
        view.revoke();
        assertThat(view.describeCapability("maximum")).isEmpty();
    }

    private static boolean initialized;

    public static class UninitializedLibrary {
        static { initialized = true; }
        public static String echo(String input) { return input; }
        public String instance() { return "no"; }
        private static int hidden() { return 0; }
    }

    @Test
    void indexingAndRegistrationDoNotInitializeTheOwner() {
        var generator = new ForgeBindingGenerator(UninitializedLibrary.class, "fixture", "1");
        String symbol = UninitializedLibrary.class.getName() + "#echo(java.lang.String)";
        assertThat(generator.discover()).containsExactly(symbol);
        generator.registerPure(catalog, symbol, "echo", "Echo");
        assertThat(initialized).isFalse();
    }
}
