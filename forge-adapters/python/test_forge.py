import unittest

from forge import Registry


class RegistryTests(unittest.TestCase):
    def test_registration_and_dispatch(self):
        registry = Registry("test", "1")

        @registry.text("test.echo", "echo", "Echo text")
        def echo(value: str) -> str:
            return value

        self.assertEqual(registry.invoke("test.echo", "☀"), "☀")
        self.assertEqual(registry.descriptors()[0]["symbol"], "echo")
        with self.assertRaises(ValueError):
            registry.text("test.echo", "other", "Echo again")(echo)
        with self.assertRaises(TypeError):
            registry.invoke("test.echo", 1)
        with self.assertRaises(KeyError):
            registry.invoke("hidden", "x")

    def test_rejects_invalid_signatures_and_results(self):
        registry = Registry("test", "1")

        async def deferred(value: str) -> str:
            return value

        def wrong(value: int) -> str:
            return str(value)

        for invalid in (deferred, wrong, lambda a, b: a):
            with self.assertRaises(TypeError):
                registry.text("test", "test", "Invalid")(invalid)

        @registry.text("test", "test", "Wrong result")
        def bad(value: str) -> str:
            return None

        with self.assertRaises(TypeError):
            registry.invoke("test", "x")
