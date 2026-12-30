package org.tavall.ai.agent.forge;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.tavall.ai.core.catalog.AIFunctionCatalog;
import org.tavall.ai.core.catalog.CallableCapability;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Demo host transport. Only the host can start a fixed worker. A failed frame retires the channel. */
final class WorkerClient implements AutoCloseable {
    enum Wire { JSON, BLOOD }

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int MAX_BODY = 1 << 20;
    private static final int MAX_HEADER = 7 * MAX_BODY;
    private long wireBytes;

    long wireBytes() {
        return wireBytes;
    }

    private final Process process;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final ExecutorService io = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());

    static WorkerClient python(Path root) throws IOException {
        return new WorkerClient(new ProcessBuilder("python3", "-B", "-E", "-s",
                root.resolve("python/worker.py").toString()));
    }

    static WorkerClient typescript(Path root) throws IOException {
        return new WorkerClient(new ProcessBuilder("node", root.resolve("typescript/worker.ts").toString()));
    }

    private WorkerClient(ProcessBuilder builder) throws IOException {
        var path = System.getenv("PATH");
        builder.environment().clear();
        if (path != null) builder.environment().put("PATH", path);
        process = builder.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        input = new DataInputStream(process.getInputStream());
        output = new DataOutputStream(process.getOutputStream());
    }

    void attach(AIFunctionCatalog catalog, String runtime, String source, Map<String, String> reviewed, Wire wire)
            throws Exception {
        JsonNode hello = exchange(this::readHeader);
        JsonNode tools = hello.path("tools");
        if (!hello.path("protocol").isInt() || hello.path("protocol").intValue() != 1
                || !tools.isArray() || tools.size() != reviewed.size()) {
            throw new IOException("Unexpected worker manifest");
        }
        var names = new HashSet<String>();
        var descriptors = JSON.treeToValue(tools, CallableCapability[].class);
        for (var tool : descriptors) {
            if (!names.add(tool.name()) || !runtime.equals(tool.runtime()) || !source.equals(tool.source())
                    || !"1".equals(tool.version()) || !tool.symbol().equals(reviewed.get(tool.name()))) {
                throw new IOException("Unreviewed binding");
            }
        }
        for (var tool : descriptors) {
            catalog.registerTextBinding(tool, value -> call(tool.name(), value, wire));
        }
    }

    private synchronized <T> T exchange(Callable<T> request) throws Exception {
        if (!process.isAlive()) throw new IOException("Worker unavailable");
        try {
            return io.submit(request).get(10, TimeUnit.SECONDS);
        } catch (Exception failure) {
            close();
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IOException("Worker transport failed", failure);
        }
    }

    private String call(String name, String value, Wire wire) throws Exception {
        if (value.length() > MAX_BODY || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException("Invalid text input");
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BODY) throw new IllegalArgumentException("Oversized input");
        return exchange(() -> {
            ObjectNode request = JSON.createObjectNode().put("name", name);
            if (wire == Wire.BLOOD) request.put("bytes", bytes.length);
            else request.put("value", value);
            byte[] header = JSON.writeValueAsBytes(request);
            output.writeInt(header.length);
            output.write(header);
            if (wire == Wire.BLOOD) output.write(bytes);
            output.flush();
            wireBytes += 4 + header.length + (wire == Wire.BLOOD ? bytes.length : 0);
            var reply = readHeader();
            if (reply.size() != 1 || reply.has("error")) throw new IOException("Worker rejected request");
            if (wire == Wire.BLOOD && reply.path("bytes").isInt()) {
                byte[] result = read(reply.get("bytes").intValue(), MAX_BODY);
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(result)).toString();
            }
            if (wire == Wire.JSON && reply.path("value").isTextual()) {
                String text = reply.get("value").textValue();
                if (text.getBytes(StandardCharsets.UTF_8).length <= MAX_BODY
                        && StandardCharsets.UTF_8.newEncoder().canEncode(text)) return text;
            }
            throw new IOException("Incorrect response type");
        });
    }

    private JsonNode readHeader() throws IOException {
        byte[] header = read(input.readInt(), MAX_HEADER);
        wireBytes += 4;
        var node = JSON.readTree(header);
        if (node == null || !node.isObject()) throw new IOException("Expected a JSON header");
        return node;
    }

    private byte[] read(int length, int limit) throws IOException {
        if (length < 0 || length > limit) throw new IOException("Invalid frame size");
        byte[] bytes = input.readNBytes(length);
        if (bytes.length != length) throw new EOFException();
        wireBytes += length;
        return bytes;
    }

    @Override public void close() {
        process.destroyForcibly();
        io.shutdownNow();
        try {
            process.waitFor(1, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
