import {readSync, writeSync} from "node:fs";
import {Registry} from "./forge.ts";

const registry = new Registry("node.intl", "1");
const segmenter = new Intl.Segmenter("en", {granularity: "grapheme"});
registry.text("unicode.reverse", "Intl.Segmenter/grapheme-reverse",
    "Reverse whole grapheme clusters, preserving emoji sequences and combining marks",
    value => Array.from(segmenter.segment(value), g => g.segment).reverse().join(""));
registry.text("unicode.compose", "String.normalize/NFC", "Normalize Unicode to NFC", value => value.normalize("NFC"));

const MAX_BODY = 1024 * 1024;
const MAX_HEADER = 7 * MAX_BODY;
const decoder = new TextDecoder("utf-8", {fatal: true, ignoreBOM: true});

function read(length: number, limit: number, eof = false): Buffer | null {
    if (!Number.isSafeInteger(length) || length < 0 || length > limit) throw Error("Bad length");
    const data = Buffer.alloc(length);
    for (let pos = 0; pos < length;) {
        const n = readSync(0, data, pos, length - pos, null);
        if (!n && !pos && eof) return null;
        if (!n) throw Error("Truncated frame");
        pos += n;
    }
    return data;
}

function write(data: Buffer) {
    for (let pos = 0; pos < data.length;) pos += writeSync(1, data, pos, data.length - pos);
}

function send(header: object, body?: Buffer) {
    const data = Buffer.from(JSON.stringify(header));
    if (data.length > MAX_HEADER) throw Error("Bad length");
    const prefix = Buffer.alloc(4);
    prefix.writeUInt32BE(data.length);
    write(prefix);
    write(data);
    if (body) write(body);
}

send({protocol: 1, tools: registry.descriptors()});
for (;;) {
    const prefix = read(4, 4, true);
    if (!prefix) break;
    const header = JSON.parse(decoder.decode(read(prefix.readUInt32BE(), MAX_HEADER)!));
    const binary = Object.hasOwn(header, "bytes");
    if (Object.keys(header).length !== 2 || typeof header.name !== "string"
        || (!binary && typeof header.value !== "string")) throw Error("Unexpected envelope");
    const value = binary ? decoder.decode(read(header.bytes, MAX_BODY)!) : header.value;
    try {
        if (Buffer.byteLength(value) > MAX_BODY) throw Error("Oversized input");
        const result = registry.invoke(header.name, value);
        const size = Buffer.byteLength(result);
        if (size > MAX_BODY) throw Error("Oversized output");
        if (binary) send({bytes: size}, Buffer.from(result));
        else send({value: result});
    } catch {
        send({error: "operation_failed"});
    }
}
