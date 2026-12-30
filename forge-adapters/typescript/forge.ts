type TextFunction = (input: string) => string;
type Entry = { symbol: string; description: string; fn: TextFunction };

/** Only statically registered functions. Neither a module path nor a function body comes from a request. */
export class Registry {
    private readonly entries = new Map<string, Entry>();
    private readonly source: string;
    private readonly version: string;

    constructor(source: string, version: string) {
        this.source = source;
        this.version = version;
    }

    text(name: string, symbol: string, description: string, fn: TextFunction) {
        if (!/^[A-Za-z_][A-Za-z0-9_.-]{0,63}$/.test(name) || typeof fn !== "function" || fn.length !== 1)
            throw new TypeError("Expected a named unary function");
        if (this.entries.has(name)) throw new Error("Duplicate capability");
        this.entries.set(name, {symbol, description, fn});
    }

    descriptors() {
        return [...this.entries.keys()].sort().map(name => {
            const {symbol, description} = this.entries.get(name)!;
            return {
                name, symbol, description, source: this.source, version: this.version,
                runtime: "typescript", effect: "pure",
                inputSchema: {type: "object", properties: {p0: {type: "string"}},
                    required: ["p0"], additionalProperties: false},
                outputSchema: {type: "string"},
            };
        });
    }

    invoke(name: string, input: string): string {
        const entry = this.entries.get(name);
        if (!entry || typeof input !== "string") throw new TypeError("Unavailable function or invalid input");
        const result = entry.fn(input);
        if (typeof result !== "string") throw new TypeError("Expected text result");
        return result;
    }
}
