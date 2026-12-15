"""Deterministic route/table replies for the ephemeral Compose rehearsal only."""
from http.server import BaseHTTPRequestHandler, HTTPServer
import json


class Route(BaseHTTPRequestHandler):
    def do_GET(self):
        coords = self.path.partition("?")[0].split("/")[-1].split(";")
        if self.path.startswith("/route/"):
            points = [list(map(float, point.split(","))) for point in coords]
            reply = {"routes": [{"distance": 12500, "duration": 1200,
                                 "geometry": {"coordinates": points}, "legs": []}]}
        else:
            reply = {"durations": [[60] for _ in coords]}
        data = json.dumps({"code": "Ok", **reply}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(data)


HTTPServer(("0.0.0.0", 5000), Route).serve_forever()
