package org.tavall.ai.core.catalog;

/**
 * A trusted host supplies a binding to one reviewed text operation. Process placement,
 * transport, timeouts and lifecycle stay with the host. Never expose this object to an agent.
 */
@FunctionalInterface
public interface ForgeTextBinding {
    String apply(String input) throws Exception;
}
