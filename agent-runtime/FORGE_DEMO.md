# Learn a text MiniAPI from examples

Run from the repository root with the project JDK. File paths passed to the Java process are relative to agent-runtime. The save command creates a new file and refuses to overwrite it.

```sh
./gradlew :agent-runtime:forgeDemo --args="--save labels.json"
./gradlew :agent-runtime:forgeDemo --args="--replay labels.json '  Hôtel   de  Ville  '"
```

The first command scans Apache Commons Lang StringUtils at runtime. The host approves six exact unary methods from the library. The agent gets two examples, a scoped view and a budget of 256 calls. It uses breadth-first search over distinct output vectors to find a pipeline up to three calls long. It never receives a solution or a Java method handle. Changing the examples changes the synthesized plan. This is a deterministic teaching example with no model service or credentials.

The second process reads the generated JSON and resolves every step against a fresh scoped catalog. Expect **hotel de ville**, zero search calls and three execution calls. A changed source, version, symbol, type or missing capability stops execution. Every invocation goes through the same view. The demo is limited to reviewed pure functions, an 8 KiB plan and 4,096 UTF-16 code units per value. Example matching cannot prove correctness for every input.

## Binding API

```java
var forge = new ForgeBindingGenerator(Math.class, "java.base", Runtime.version().toString());
var candidates = forge.discover();
forge.registerPure(catalog, "java.lang.Math#max(int,int)", "math.max", "Larger integer");
var descriptor = view.describeCapability("math.max").orElseThrow();
var result = view.invokeResult(descriptor.name(), mapper.createObjectNode().put("p0", 2).put("p1", 7));
```

The trusted host selects the class, provenance and exact reviewed symbol. Use a real policy and audit sink in a service. Discovery lists supported signatures without publishing them. Only public static methods with int, boolean or non-null String scalar contracts are supported. Arguments use stable positional names. The host must verify purity, resource limits, library identity and provenance. Never let a caller supply a class name or register a candidate. The generator creates a runtime binding, with no arbitrary source compilation.

The portable descriptor contains JSON schemas, symbol, source, version, runtime and effect. Discovery does not grant access. Existing Java annotations and MCP publication remain available. The sample plan format, agent and dependency are test-only. Cross-language importers, persistent approval, general plan execution and runtime placement remain outside this initial slice of issue #43.

## Drive Forge from a coding agent

Give the agent a goal, an empty file to write and the [discovery, probe and replay commands](../forge-adapters/README.md). These commands bypass the example search. The agent writes the plan outside the host. The host never evaluates model-generated code. Each command creates a new catalog and enforces a fresh per-command budget. Use an outer harness for a total session budget, file isolation and credentials.

The [sign plan](../forge-adapters/sign.json) came from a separate LLM agent asked for uppercase mirror signage from HTML-escaped text. It discovered the scoped tools, tried three operations individually and wrote the plan. It had to correct the replay path because the CLI ran in a different directory. The commands below replay that saved result on either wire. Replay needs no LLM.

```sh
./gradlew :agent-runtime:forgeDemo --args="--polyglot --replay ../forge-adapters/sign.json 'Caf&eacute; &amp; Co'"
./gradlew :agent-runtime:forgeDemo --args="--blood --replay ../forge-adapters/sign.json 'Caf&eacute; &amp; Co'"
```

Both should produce `OC & ÉFAC` in three calls. A useful second case is `Café  &amp; 👩🏽‍💻`. Reversing whole graphemes keeps the accent with its letter and the emoji intact.
