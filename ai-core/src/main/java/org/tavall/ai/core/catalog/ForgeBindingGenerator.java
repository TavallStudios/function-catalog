package org.tavall.ai.core.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.tavall.ai.core.schema.AIFunctionSchemaGenerator;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Trusted host API for public static scalar methods. Inspection never constructs the owner
 * or invokes a candidate. Only a host-reviewed exact signature can become a pure binding.
 */
public final class ForgeBindingGenerator {
    private static final Set<Class<?>> SCALARS = Set.of(int.class, boolean.class, String.class);
    private final Map<String, Method> candidates = new TreeMap<>();
    private final String source;
    private final String version;

    public ForgeBindingGenerator(Class<?> owner, String source, String version) {
        if (!Modifier.isPublic(owner.getModifiers()) || owner.isHidden() || owner.isSynthetic()) {
            throw new IllegalArgumentException("A public library class is required");
        }
        this.source = source;
        this.version = version;
        for (Method method : owner.getDeclaredMethods()) {
            int modifiers = method.getModifiers();
            if (!Modifier.isPublic(modifiers) || !Modifier.isStatic(modifiers) || method.isSynthetic()
                    || Modifier.isNative(modifiers) || method.isBridge() || !method.canAccess(null)
                    || !SCALARS.contains(method.getReturnType())
                    || !Arrays.stream(method.getParameterTypes()).allMatch(SCALARS::contains)) continue;
            String parameters = Arrays.stream(method.getParameterTypes()).map(Class::getName)
                    .collect(Collectors.joining(","));
            String symbol = owner.getName() + "#" + method.getName() + "(" + parameters + ")";
            if (candidates.putIfAbsent(symbol, method) != null) {
                throw new IllegalArgumentException("Ambiguous symbol " + symbol);
            }
        }
    }

    /** For review by the host. Agent discovery goes through the scoped catalog view. */
    public List<String> discover() {
        return List.copyOf(candidates.keySet());
    }

    /** Purity is asserted by the host, never inferred from the signature or supplied by the agent. */
    public void registerPure(AIFunctionCatalog catalog, String symbol, String name, String description) {
        Method method = candidates.get(symbol);
        if (method == null) throw new IllegalArgumentException("Unsupported or unknown signature: " + symbol);
        if (!name.matches("[a-zA-Z_][a-zA-Z0-9_.-]{0,63}")) throw new IllegalArgumentException("Invalid name");
        catalog.registerGenerated(method, source, version, symbol, name, description);
    }

    static List<AIFunctionParameterDefinition> parameters(Method method, ObjectMapper mapper) {
        List<AIFunctionParameterDefinition> result = new ArrayList<>();
        for (Class<?> type : method.getParameterTypes()) {
            int index = result.size();
            result.add(new AIFunctionParameterDefinition(index, "p" + index, "", mapper.constructType(type), true));
        }
        return List.copyOf(result);
    }

    static ObjectNode scalarSchema(AIFunctionSchemaGenerator generator, Class<?> type) {
        ObjectNode schema = generator.generateTypeSchema(type);
        if (type == int.class) schema.put("minimum", Integer.MIN_VALUE).put("maximum", Integer.MAX_VALUE);
        return schema;
    }

    static void validateScalar(Class<?> type, JsonNode value) {
        if (type == String.class && value.isTextual()) return;
        if (type == boolean.class && value.isBoolean()) return;
        if (type == int.class && value.isIntegralNumber() && value.canConvertToInt()) return;
        throw new IllegalArgumentException("Expected " + type.getSimpleName() + " scalar");
    }
}
