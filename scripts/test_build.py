"""Validate failure modes separately from the Groovy behavior tests."""
import unittest
from unittest.mock import patch
from build import assemble


class IncludeTests(unittest.TestCase):
    def test_invalid(self):
        for text in ['no include', ' #include gouglabs.Health', '#include other.Logging',
                     '#include gouglabs.Logging\n#include gouglabs.Logging', '#include gouglabs.Missing']:
            with self.subTest(text=text), self.assertRaises((ValueError, FileNotFoundError)):
                assemble('example', text)

    def test_unsupported_library(self):
        for addition in ['String lostMethod() { return "lost" }', '#include gouglabs.Logging']:
            library = ("library(name: 'Health', namespace: 'gouglabs')\n" + addition +
                       "\nString glHealthVersion() { 'test' }")
            with patch('build.Path.read_text', return_value=library), self.assertRaises(ValueError):
                assemble('example', '#include gouglabs.Health')

    def test_flat_output(self):
        result = assemble('example', '#include gouglabs.Health\n#include gouglabs.Utilities')
        self.assertNotIn('#include', result)
        self.assertNotIn('library(', result)
        self.assertLess(result.index('glHealthVersion'), result.index('glUtilitiesVersion'))


if __name__ == '__main__':
    unittest.main()
