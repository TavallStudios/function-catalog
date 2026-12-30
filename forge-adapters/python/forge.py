"""Small native registry for reviewed str -> str functions. No imports from wire data."""
import inspect
import re


class Registry:
    def __init__(self, source, version):
        self.source = source
        self.version = version
        self._entries = {}

    def text(self, name, symbol, description):
        def register(fn):
            sig = inspect.signature(fn)
            params = list(sig.parameters.values())
            if (not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_.-]{0,63}", name)
                    or len(params) != 1 or params[0].annotation not in (str, "str")
                    or params[0].kind not in (inspect.Parameter.POSITIONAL_ONLY,
                                              inspect.Parameter.POSITIONAL_OR_KEYWORD)
                    or sig.return_annotation not in (str, "str")
                    or inspect.iscoroutinefunction(fn) or inspect.isgeneratorfunction(fn)):
                raise TypeError("Expected a named synchronous str -> str function")
            if name in self._entries:
                raise ValueError("Duplicate capability")
            self._entries[name] = (fn, symbol, description)
            return fn
        return register

    def descriptors(self):
        return [dict(name=name, description=desc, source=self.source, version=self.version,
                     symbol=symbol, runtime="python", effect="pure",
                     inputSchema={"type": "object", "properties": {"p0": {"type": "string"}},
                                  "required": ["p0"], "additionalProperties": False},
                     outputSchema={"type": "string"})
                for name, (_, symbol, desc) in sorted(self._entries.items())]

    def invoke(self, name, value):
        if not isinstance(value, str):
            raise TypeError("Expected text")
        result = self._entries[name][0](value)
        if not isinstance(result, str):
            raise TypeError("Expected text result")
        return result
