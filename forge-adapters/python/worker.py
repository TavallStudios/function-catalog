"""Reference stdio worker. Only used behind a host-owned catalog view."""
import html
import json
import struct
import sys

from forge import Registry

MAX_BODY = 1024 * 1024
MAX_HEADER = 7 * MAX_BODY
registry = Registry("python.stdlib", "1")


@registry.text("html.decode", "html.unescape", "Decode HTML entities and numeric character references once")
def decode(value: str) -> str:
    return html.unescape(value)


@registry.text("html.encode", "html.escape", "Escape HTML special characters including quotes")
def encode(value: str) -> str:
    return html.escape(value)


@registry.text("unicode.collapseSpace", "str.split/str.join",
               "Trim and collapse Unicode whitespace runs including nonbreaking spaces to one ASCII space")
def collapse_space(value: str) -> str:
    return " ".join(value.split())


def send(header, body=b""):
    data = json.dumps(header, ensure_ascii=False, separators=(",", ":")).encode()
    if len(data) > MAX_HEADER or len(body) > MAX_BODY:
        raise ValueError("Frame too large")
    out = sys.stdout.buffer
    out.write(struct.pack(">I", len(data)))
    out.write(data)
    out.write(body)
    out.flush()


def read(size, limit):
    if type(size) is not int or not 0 <= size <= limit:
        raise ValueError("Bad length")
    data = sys.stdin.buffer.read(size)
    if len(data) != size:
        raise EOFError("Truncated frame")
    return data


def main():
    send({"protocol": 1, "tools": registry.descriptors()})
    while prefix := sys.stdin.buffer.read(4):
        header = json.loads(read(struct.unpack(">I", prefix)[0], MAX_HEADER).decode())
        binary = "bytes" in header
        if set(header) != {"name", "bytes" if binary else "value"}:
            raise ValueError("Unexpected envelope")
        value = read(header["bytes"], MAX_BODY).decode() if binary else header["value"]
        try:
            if len(value.encode()) > MAX_BODY:
                raise ValueError("Oversized input")
            output = registry.invoke(header["name"], value)
            data = output.encode()
            if len(data) > MAX_BODY:
                raise ValueError("Oversized output")
        except (LookupError, TypeError, ValueError, AttributeError):
            send({"error": "operation_failed"})
            continue
        if binary:
            send({"bytes": len(data)}, data)
        else:
            send({"value": output})


if __name__ == "__main__":
    main()
