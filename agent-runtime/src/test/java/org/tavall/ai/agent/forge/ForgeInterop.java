package org.tavall.ai.agent.forge;

import org.tavall.ai.core.catalog.AIFunctionCatalogView;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.tavall.ai.agent.forge.ForgeDemo.JSON;

/** Opt-in validation with native runtimes. Startup and manifest discovery are outside the timings. */
public final class ForgeInterop {
    private static final Path ROOT = Path.of("../forge-adapters").toAbsolutePath().normalize();
    private static final int SAMPLES = 80;

    public static void main(String[] args) throws Exception {
        try (var py = WorkerClient.python(ROOT); var ts = WorkerClient.typescript(ROOT);
             var pyRaw = WorkerClient.python(ROOT); var tsRaw = WorkerClient.typescript(ROOT)) {
            var json = new Host(py, ts, WorkerClient.Wire.JSON);
            var blood = new Host(pyRaw, tsRaw, WorkerClient.Wire.BLOOD);
            var plan = JSON.readValue(ROOT.resolve("sign.json").toFile(), TextMiniAPI.class);
            for (var host : List.of(json, blood)) {
                check(host.view, plan, "Caf&eacute; &amp; Co", "OC & ÉFAC");
                check(host.view, plan, "Cafe\u0301  &amp; 👩🏽‍💻", "👩🏽‍💻 &  E\u0301FAC");
                check(host.view, plan, "", "");
                check(host.view, plan, "\uFEFF\n\0\"🇨🇦", "🇨🇦\"\0\n\uFEFF");
                var hidden = host.view.narrow(f -> !f.getName().equals("unicode.reverse")).withInvocationLimit(3);
                long before = host.bytes();
                try {
                    plan.execute(hidden, "private");
                    throw new AssertionError("Hidden step allowed");
                } catch (IllegalStateException expected) {
                    if (hidden.invocationCount() != 0 || host.bytes() != before) throw new AssertionError("Partial replay");
                }
                var spaces = JSON.createObjectNode().put("p0", " a\u00a0\u00a0b\t\nc ");
                var collapsed = host.view.invokeResult("unicode.collapseSpace", spaces);
                if (!collapsed.isSuccess() || !"a b c".equals(collapsed.getPayload().textValue())) {
                    throw new AssertionError("Unicode whitespace handling");
                }
                String large = "é".repeat(524288);
                if (!host.chain(large).equals("É".repeat(524288))) throw new AssertionError("Frame boundary");
                before = host.bytes();
                if (host.view.invokeResult("html.decode", JSON.createObjectNode().put("p0", large + "!")).isSuccess()
                        || host.bytes() != before) throw new AssertionError("Oversized input dispatched");
            }
            if (Arrays.asList(args).contains("--benchmark")) {
                System.out.println("profile,input_bytes,wire,roundtrip_bytes,samples,p50_us,p95_us");
                for (int size : new int[]{256, 4096, 65536, 262144}) {
                    compare(json, blood, "plain", size, "Tavall 7 ", "TAVALL 7 ");
                    compare(json, blood, "escaped", size, "Cafe\u0301 &amp; \"A\"\n", "CAFÉ & \"A\"\n");
                }
            }
            for (var host : List.of(json, blood)) {
                // An oversized response must retire the channel. No retry or stale data on the next call.
                var expansion = JSON.createObjectNode().put("p0", "&".repeat(250000));
                var small = JSON.createObjectNode().put("p0", "x");
                if (host.view.invokeResult("html.encode", expansion).isSuccess()
                        || host.view.invokeResult("html.decode", small).isSuccess()) {
                    throw new AssertionError("Expected a retired Python channel");
                }
            }
            System.err.println("Forge interop passed on JSON and Blood");
        }
    }

    private static void check(AIFunctionCatalogView parent, TextMiniAPI plan, String input, String expected) {
        var view = parent.withInvocationLimit(3);
        if (!expected.equals(plan.execute(view, input)) || view.invocationCount() != 3) {
            throw new AssertionError("Incorrect replay");
        }
    }

    private static void compare(Host json, Host blood, String profile, int size, String unit, String result) {
        int length = unit.getBytes(StandardCharsets.UTF_8).length;
        String padding = " ".repeat(size % length);
        String value = unit.repeat(size / length) + padding;
        String expected = result.repeat(size / length) + padding;
        for (int i = -25; i < SAMPLES; i++) {
            Host first = i % 2 == 0 ? json : blood;
            first.sample(i, value, expected);
            (first == json ? blood : json).sample(i, value, expected);
        }
        json.report(profile, size);
        blood.report(profile, size);
    }

    private static final class Host {
        private final WorkerClient python;
        private final WorkerClient typescript;
        private final WorkerClient.Wire wire;
        private final AIFunctionCatalogView view;
        private final long[] timings = new long[SAMPLES];
        private long volume;

        Host(WorkerClient python, WorkerClient typescript, WorkerClient.Wire wire) throws Exception {
            this.python = python;
            this.typescript = typescript;
            this.wire = wire;
            var demo = new ForgeDemo();
            demo.attach(python, typescript, wire);
            view = demo.scoped();
        }

        long bytes() {
            return python.wireBytes() + typescript.wireBytes();
        }

        // Use scoped calls directly to measure sizes beyond the example MiniAPI's 4096 character limit.
        String chain(String input) {
            for (var name : List.of("html.decode", "unicode.compose", "text.toRootUpperCase")) {
                var result = view.invokeResult(name, JSON.createObjectNode().put("p0", input));
                if (!result.isSuccess()) throw new AssertionError(result.getErrorCode());
                input = result.getPayload().textValue();
            }
            return input;
        }

        void sample(int index, String value, String expected) {
            long before = bytes();
            long start = System.nanoTime();
            String output = chain(value);
            long elapsed = System.nanoTime() - start;
            if (!expected.equals(output)) throw new AssertionError("Output mismatch");
            if (index >= 0) {
                timings[index] = elapsed;
                volume += bytes() - before;
            }
        }

        void report(String profile, int size) {
            Arrays.sort(timings);
            System.out.printf(Locale.ROOT, "%s,%d,%s,%d,%d,%.1f,%.1f%n", profile, size, wire,
                    volume / SAMPLES, SAMPLES, timings[SAMPLES / 2 - 1] / 1e3, timings[SAMPLES * 95 / 100 - 1] / 1e3);
            volume = 0;
        }
    }
}
