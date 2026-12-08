#!/usr/bin/env python3
"""Recorded-response stub of the Anthropic Messages API (POST /v1/messages) for local tests.

Used while no general-dev Anthropic key is available. Replies keep the real Messages response
shape (content[0].text holds the json_schema output). The reply is picked by the asset name in
the request: FilterBottle -> the 3 planted defects; Box -> a hallucination payload naming parts
that do not exist (T8). Every request is appended to the log file given as argv[2].
"""
import json
import sys
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

REPLIES = {
    "FilterBottle": {
        "defects": [
            {"part": "Mount_Bracket", "issue": "Mount bracket intersects the filter core by about 10 mm; parts would collide when assembled.", "severity": "high"},
            {"part": "Filter_Core", "issue": "Filter core has no clearance to the bracket; the cartridge cannot be removed without disassembly.", "severity": "medium"},
            {"part": "Pump_Base", "issue": "Pump base sits flush on the shell with no fillet; thin wall likely at the joint.", "severity": "low"},
        ],
        "scale": "Plausible: overall height measured about 0.30 m, matching a handheld filter bottle.",
        "licence": "CC0-1.0 (from asset extras)",
    },
    "Box": {
        "defects": [
            {"part": "Hinge_Left", "issue": "Hinge pin is missing its retaining clip.", "severity": "high"},
            {"part": "Lid_Gasket", "issue": "Gasket overlaps the lid edge by 3 mm.", "severity": "medium"},
            {"part": "Handle_Grip", "issue": "Grip texture is stretched along the handle.", "severity": "low"},
        ],
        "scale": "Plausible: a 1 m cube.",
        "licence": "CC-BY 4.0 (from asset copyright)",
    },
}
# T13 perf runs push their fixture as model.glb; give it 3 cards so the AI list is open during the trace.
REPLIES["model"] = REPLIES["FilterBottle"]
EMPTY = {"defects": [], "scale": "Unknown: no measurements given.", "licence": "none found"}


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_POST(self):
        if self.path != "/v1/messages":
            self.send_error(404)
            return
        body = json.loads(self.rfile.read(int(self.headers.get("content-length", 0))) or b"{}")
        text = " ".join(
            c.get("text", "") for m in body.get("messages", []) for c in (m.get("content") if isinstance(m.get("content"), list) else [])
        )
        asset = next((k for k in REPLIES if f'"asset":"{k}' in text.replace(" ", "")), None)
        reply = REPLIES.get(asset, EMPTY)
        out = {
            "id": "msg_stub_" + uuid.uuid4().hex[:20],
            "type": "message",
            "role": "assistant",
            "model": body.get("model"),
            "content": [{"type": "text", "text": json.dumps(reply)}],
            "stop_reason": "end_turn",
            "stop_sequence": None,
            "usage": {"input_tokens": 0, "output_tokens": 0},
        }
        with open(LOG, "a") as f:
            f.write(json.dumps({"asset": asset, "model": body.get("model"), "has_key": bool(self.headers.get("x-api-key")),
                                "version": self.headers.get("anthropic-version"), "format": body.get("output_config", {}).get("format", {}).get("type")}) + "\n")
        data = json.dumps(out).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8791
    LOG = sys.argv[2] if len(sys.argv) > 2 else "/dev/null"
    ThreadingHTTPServer(("127.0.0.1", port), H).serve_forever()
