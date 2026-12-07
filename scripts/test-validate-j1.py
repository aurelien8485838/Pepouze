import importlib.util
import pathlib
import json
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('validation', pathlib.Path(__file__).with_name('validate-j1.py'))
v = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v)

class ValidationTest(unittest.TestCase):
    def test_failure_retained(self):
        with tempfile.TemporaryDirectory() as tmp:
            result = v.run('fail', [v.sys.executable, '-c', 'raise SystemExit(7)'], pathlib.Path(tmp))
            self.assertEqual(result['exit'], 7)
            self.assertEqual(result['status'], 'failed')
    def test_no_network_by_default(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(v, 'run', return_value={'status':'executed_ok'}), patch.object(v, 'acquire') as acquire:
            result = v.campaign(pathlib.Path(tmp), False)
            acquire.assert_not_called()
            self.assertEqual(result[-1]['status'], 'not_requested')
            report = json.loads((pathlib.Path(tmp) / 'report.json').read_text(encoding='utf-8'))
            self.assertEqual(report['candidate'], v.candidate_id())
            self.assertFalse(report['admission'])
            self.assertFalse(report['closure'])
    def test_invalid_candidate_identity_refused(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(v, "ROOT", pathlib.Path(tmp)):
            (pathlib.Path(tmp) / "CANDIDATE-ID").write_text("unknown", encoding="ascii")
            with self.assertRaises(ValueError):
                v.candidate_id()

    def test_empty_download_refused(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(v, 'run', return_value={'status':'executed_ok'}):
            (pathlib.Path(tmp)/'download-file.log').write_bytes(b'200')
            self.assertEqual(v.acquire('file', 'https://example.org', pathlib.Path(tmp))['status'], 'failed')
    def test_candidate_not_admitted(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(v, 'run', return_value={'status':'executed_ok'}):
            folder = pathlib.Path(tmp)
            (folder/'file.part').write_bytes(b'example.org\n')
            (folder/'download-file.log').write_bytes(b'200')
            result = v.acquire('file','https://example.org',folder)
            self.assertEqual(result['status'], 'candidate_only')
            self.assertEqual(result['sha256'], v.digest(folder/'file'))

    def test_redirect_refused(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(v, 'run', return_value={'status':'executed_ok'}):
            folder = pathlib.Path(tmp)
            (folder/'file.part').write_bytes(b'redirect')
            (folder/'download-file.log').write_bytes(b'302')
            self.assertEqual(v.acquire('file','https://example.org',folder)['status'], 'failed')
            self.assertFalse((folder/'file.part').exists())

if __name__ == '__main__': unittest.main()
