import hashlib
import json
import pathlib
import tempfile
import unittest
from unittest.mock import Mock

import local_adapter as a

REQUEST = {"language": "es", "task": "summary", "instruction": "Resume.",
           "segments": [{"id": "s1", "start_ms": 0, "end_ms": 1000,
                         "text": "La fecha todavía no está confirmada."}]}
OUTPUT = {"text": "Fecha sin confirmar.", "evidence": [{"segment_id": "s1",
          "quote": "La fecha todavía no está confirmada."}], "clips": []}

def response(value=OUTPUT, finish="stop"):
    return {"choices": [{"finish_reason": finish,
                         "message": {"content": json.dumps(value)}}]}

class AdapterChecks(unittest.TestCase):
    def test_runtime_controls_completion(self):
        self.assertTrue(a.decode(response())["complete"])
        for finish in ("length", None, "tool_calls"):
            with self.assertRaises(ValueError):
                a.decode(response(finish=finish))

    def test_reject_model_completion_claim(self):
        with self.assertRaises(ValueError):
            a.decode(response({**OUTPUT, "complete": True}))

    def test_invalid_evidence_and_clip(self):
        for patch in ({"evidence": []}, {"evidence": [{"segment_id": "s1", "quote": ""}]},
                      {"clips": [{"start_ms": True, "end_ms": 10}]},
                      {"clips": [{"start_ms": 20, "end_ms": 10}]}):
            with self.assertRaises(ValueError):
                a.decode(response({**OUTPUT, **patch}))

    def test_reject_duplicate_json_fields(self):
        r = response()
        r["choices"][0]["message"]["content"] = '{"text":"a","text":"b","evidence":[],"clips":[]}'
        with self.assertRaisesRegex(ValueError, "Duplicate JSON key"):
            a.decode(r)

    def test_evidence_against_source(self):
        for evidence in ([{"segment_id": "missing", "quote": REQUEST["segments"][0]["text"]}],
                         [{"segment_id": "s1", "quote": "Invented fact."}],
                         [{"segment_id": "s1", "quote": "fecha"}]):
            with self.assertRaisesRegex(ValueError, "Unanchored quotation"):
                a.validate_against_source({**OUTPUT, "evidence": evidence}, REQUEST)

    def test_clip_proposals_against_source(self):
        req = {**REQUEST, "task": "clips"}
        valid = {"start_ms": 0, "end_ms": 1000}
        a.validate_against_source({**OUTPUT, "clips": [valid]}, req)
        for clips in ([], [valid, valid], [{"start_ms": 1, "end_ms": 1000}],
                      [{"start_ms": 0, "end_ms": 1001}]):
            with self.assertRaises(ValueError):
                a.validate_against_source({**OUTPUT, "clips": clips}, req)
        with self.assertRaisesRegex(ValueError, "Unexpected clip proposals"):
            a.validate_against_source({**OUTPUT, "clips": [valid]}, REQUEST)

    def test_digest(self):
        with tempfile.TemporaryDirectory() as d:
            p = pathlib.Path(d) / "fake.gguf"
            data = b"GGUF synthetic bytes, not model weights"
            p.write_bytes(data)
            a.verify_model(p, hashlib.sha256(data).hexdigest())
            with self.assertRaises(ValueError):
                a.verify_model(p, "0"*64)
            p.write_bytes(b"wrong format")
            with self.assertRaises(ValueError):
                a.verify_model(p, hashlib.sha256(b"wrong format").hexdigest())

    def test_source_validation(self):
        for patch in ({"segments": []}, {"segments": REQUEST["segments"]*2},
                      {"gold": "not allowed"}):
            with self.assertRaises(ValueError):
                a.request_messages({**REQUEST, **patch})

    def test_adapter_contract_mock_not_inference(self):
        backend = Mock()
        backend.create_chat_completion.return_value = response()
        self.assertTrue(a.infer(backend, REQUEST, 128)["complete"])
        args = backend.create_chat_completion.call_args.kwargs
        self.assertFalse(args["stream"])
        self.assertEqual(args["max_tokens"], 128)
        self.assertEqual(args["response_format"], {"type": "json_object"})
        self.assertEqual(json.loads(args["messages"][1]["content"]), REQUEST)

if __name__ == "__main__":
    unittest.main()
