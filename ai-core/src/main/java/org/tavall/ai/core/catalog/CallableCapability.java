package org.tavall.ai.core.catalog;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** Portable discovery data. The provider keeps the executable binding and credentials private. */
public record CallableCapability(
        String name, String description, String source, String version, String symbol,
        String runtime, String effect, ObjectNode inputSchema, ObjectNode outputSchema
) {
    public CallableCapability {
        for (String text : new String[]{name, description, source, version, symbol, runtime, effect}) {
            if (text == null || text.isBlank()) throw new IllegalArgumentException("Incomplete capability");
        }
        inputSchema = inputSchema.deepCopy();
        outputSchema = outputSchema.deepCopy();
    }

    @Override public ObjectNode inputSchema() { return inputSchema.deepCopy(); }
    @Override public ObjectNode outputSchema() { return outputSchema.deepCopy(); }
}
