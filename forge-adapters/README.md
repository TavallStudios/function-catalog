# Forge text adapters

This is a first Python and TypeScript slice of [#43](https://github.com/TavallStudios/function-catalog/issues/43). A trusted local test host runs a JVM library and two persistent workers for the lifetime of a command. Only the test host launches processes. The catalog owns registration, schemas, publication, policy, invocation and revocation. The model chooses a composition. A real execution host must enforce runtime placement, provenance, resource limits and isolation.

## Try a new goal

From the repository root, use JDK 25, Python 3.12 and Node 24 on PATH. The native workers have no package dependencies. Use a trusted checkout and synthetic inputs. The CLI prints the supplied data.

```sh
./gradlew -q :agent-runtime:forgeDemo --args="--polyglot --discover"
./gradlew -q :agent-runtime:forgeDemo --args="--polyglot --call html.decode 'A &amp; B'"
./gradlew -q :agent-runtime:forgeDemo --args="--blood --replay ../forge-adapters/sign.json 'Caf&eacute; &amp; Co'"
```

For a fresh experiment, give an LLM the following task without the example plan or solution.

> A vendor needs uppercase mirror signage from HTML-escaped text. Preserve spaces, accents and whole emoji. Discover the available operations, test candidates and write your own sign.json. Verify the output on two new inputs.

Expose only the three CLI operations to the agent. Have the harness supply a fixed directory for plans and resolve file paths before launching Gradle. Use an argument array for arbitrary input. The discovery result contains the plan format, step limit and scoped descriptors. The eligible count is for JVM signatures before review. Copy name, source, version and symbol from a descriptor into each step. An example with one step follows.

```json
{"format":"forge.text/1","steps":[{"name":"html.decode","source":"python.stdlib","version":"1","symbol":"html.unescape"}]}
```

Every step receives the previous text as p0. Replay validates the whole plan before dispatch, then rechecks authority on each call. The [demo limits](../agent-runtime/FORGE_DEMO.md) apply. The agent gets no control over module imports, executables or registration. A standalone CLI is a development tool. It assumes a trusted working directory and offers no sandbox for arbitrary shell commands.

For raw labels with nonbreaking spaces, compare `text.normalizeSpace` and `unicode.collapseSpace`. Commons Lang can leave consecutive ordinary spaces after converting a run of nonbreaking spaces. The Python operation splits on Unicode whitespace before joining the fields. Choose by semantics, even when both signatures match.

## Native registration and trust

- Python uses `@registry.text(name, symbol, description)` on an annotated synchronous function. The registry inspects its signature and validates text at dispatch.
- TypeScript uses `registry.text(name, symbol, description, fn)` with a typed unary function. Node strips types. Runtime checks cover arity, input and output.
- Both publish the same required p0 string and string result as the Java generator. Version 1 identifies each adapter contract. It does not pin the interpreter, standard library or ICU data. Pin those separately for reproducibility.
- The host verifies the exact manifest against reviewed names, symbols, source, version and runtime. It supplies a separate callable to `AIFunctionCatalog.registerTextBinding`. The catalog checks the schema and effect. The host must establish purity and trust in the code itself. No descriptor proves either property.
- A Rust adapter can implement the same registry, descriptor and protocol and be explicitly approved by a host. Arbitrary package scans, manifest imports and non-text native contracts are still open.

## Local transport experiment

Both modes start with a framed JSON manifest containing protocol 1 and tools. Each frame starts with a four-byte unsigned big-endian JSON header length, followed by UTF-8 JSON. One request can be outstanding per worker. JSON mode sends name and value, and returns value. Experimental Blood mode replaces value with an integer bytes field followed by exactly that many raw UTF-8 bytes. Errors use an error field. This saves JSON escaping and parsing of the body while retaining copies through OS pipes. Each transfer allows a 7 MiB header and a 1 MiB text body. The host retires the worker on a malformed or failed exchange or a ten-second timeout. There is no shared memory, network service or automatic mode switch.

## Verify and measure

```sh
python3 -B -m unittest discover -s forge-adapters/python
node --test forge-adapters/typescript/forge.test.ts
./gradlew :agent-runtime:forgeInterop
./gradlew -q :agent-runtime:forgeInterop --args=--benchmark
```

The opt-in task verifies the agent plan on both wires, denial before partial replay and frame limits. It keeps native prerequisites out of JVM-only builds. The benchmark sends HTML decoding to Python, NFC composition to TypeScript and uppercasing to Commons Lang through scoped invocations. It uses direct catalog calls to measure inputs larger than the MiniAPI limit. It alternates persistent worker pairs, checks every output, skips 25 warmups per case and reports nearest-rank p50 and p95 over 80 samples per mode. Roundtrip bytes count both pipes in both directions including framing. Startup, discovery, model time and network costs are excluded. Keep JSON as the baseline and measure the actual workload before choosing Blood.
