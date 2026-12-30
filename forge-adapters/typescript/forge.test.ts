import assert from "node:assert/strict";
import {test} from "node:test";
import {Registry} from "./forge.ts";

test("register and dispatch only declared functions", () => {
    const registry = new Registry("test", "1");
    registry.text("test.echo", "echo", "Echo text", value => value);
    assert.equal(registry.invoke("test.echo", "☀"), "☀");
    assert.equal(registry.descriptors()[0].symbol, "echo");
    assert.throws(() => registry.text("test.echo", "other", "Echo again", value => value));
    assert.throws(() => registry.invoke("toString", "x"));
    // @ts-expect-error Verify unchecked JavaScript callers too.
    assert.throws(() => registry.invoke("test.echo", 3));
});

test("reject malformed names, arity and non-text results", () => {
    const registry = new Registry("test", "1");
    assert.throws(() => registry.text("bad name", "echo", "Invalid", value => value));
    assert.throws(() => registry.text("zero", "zero", "Invalid", () => ""));
    // @ts-expect-error Verify return values even if a caller bypasses TypeScript.
    registry.text("bad", "bad", "Wrong result", value => value.length);
    assert.throws(() => registry.invoke("bad", "x"));
});
