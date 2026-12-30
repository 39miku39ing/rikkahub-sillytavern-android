import importlib
import json
import os
from pathlib import Path
import sys
import tempfile
import types
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'main/python'))
import codecheck
import executor
import native_page_guard as guard


class NativePageGuardTest(unittest.TestCase):
    def setUp(self):
        original = sys.meta_path[:]
        self.addCleanup(setattr, sys, 'meta_path', original)
        self.assertNotIn(guard._guard, sys.meta_path)
        guard.install('16 KB: use pure Python')

    def test_repeated_install_and_dependency_coverage(self):
        guard.install('16 KB: use pure Python')
        self.assertEqual(sys.meta_path.count(guard._guard), 1)
        for name in ('numpy', 'pandas', 'regex', 'cryptography.hazmat.bindings._rust',
                     'lxml.etree', 'lxml.objectify', 'PIL._imagingft'):
            with self.subTest(name=name), self.assertRaisesRegex(ImportError, '16 KB'):
                sys.meta_path[0].find_spec(name, None)
        for name in ('numpy_financial', 'PIL.Image', 'PIL._imaging', 'lxml', 're'):
            self.assertIsNone(guard._guard.find_spec(name))

    def test_dynamic_import_and_executor_recovery(self):
        with self.assertRaisesRegex(ImportError, '16 KB'):
            importlib.import_module('pandas')
        with tempfile.TemporaryDirectory() as workdir:
            cwd = os.getcwd()
            try:
                failed = json.loads(executor.execute('import numpy', workdir))
                self.assertIn('numpy: 16 KB', failed['error'])
                ok = json.loads(executor.execute('import statistics\nstatistics.mean([1, 3])', workdir))
                self.assertEqual(ok['result'], '2')
            finally:
                os.chdir(cwd)

    def test_indirect_import_stops_before_dependency_loader(self):
        with tempfile.TemporaryDirectory() as workdir, patch.object(sys, 'path', [workdir] + sys.path):
            Path(workdir, 'indirect_dependency.py').write_text('from numpy.linalg import solve\n')
            Path(workdir, 'numpy.py').write_text('raise AssertionError("loader reached")\n')
            with self.assertRaisesRegex(ImportError, 'numpy: 16 KB'):
                importlib.import_module('indirect_dependency')

    def test_xml_check_falls_back_without_loading_etree_extension(self):
        package = types.ModuleType('lxml')
        package.__path__ = []
        with patch.dict(sys.modules, {'lxml': package}):
            sys.modules.pop('lxml.etree', None)
            self.assertTrue(codecheck.check_structured('<a/>', 'xml')['syntax_ok'])
            self.assertFalse(codecheck.check_structured('<a>', 'xml')['syntax_ok'])
            self.assertNotIn('lxml.etree', sys.modules)
