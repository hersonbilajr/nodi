"""Bounded rehearsal for the loopback demo only. No third-party destinations."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import json
import math
import runpy
import statistics
import time
import uuid

demo = runpy.run_path(str(Path(__file__).with_name("demo-match.py")))
call, login = demo["call"], demo["login"]
rider = login("+258840000007")
admin = login("+258840000004")
journey = {"origin": {"lat": -25.9692, "lon": 32.5732},
           "destination": {"lat": -25.9622, "lon": 32.4589}}


def bench(name, amount, fn):
    def measure(i):
        start = time.perf_counter()
        value = fn(i)
        return (time.perf_counter() - start) * 1000, value
    start = time.perf_counter()
    with ThreadPoolExecutor(8) as pool:
        pairs = list(pool.map(measure, range(amount)))
    elapsed = time.perf_counter() - start
    times = sorted(t for t, _ in pairs)
    print(f"{name}: {amount} OK | {amount/elapsed:.1f} req/s | "
          f"p50 {statistics.median(times):.1f} ms | p95 {times[math.ceil(.95*amount)-1]:.1f} ms")
    return [value for _, value in pairs]


quotes = bench("Cotações", 40, lambda i: call("quotes", rider, journey)["quotes"])
if any(len(row) != 3 for row in quotes):
    raise RuntimeError("Espera-se o catálogo inicial.")
key = str(uuid.uuid4())
payload = {"quoteId": quotes[0][0]["id"], "requestKey": key}
trips = bench("Repetições do pedido", 32, lambda i: call("trips", rider, payload)["id"])
if len(set(trips)) != 1:
    raise RuntimeError("Pedido duplicado.")
bench("Estado da viagem", 120, lambda i: call("trips/" + trips[0], rider)["status"])
call("live/" + trips[0] + "/commands", rider,
     {"action": "CANCELLED", "nonce": str(uuid.uuid4()), "expectedFee": 0})
bench("Histórico", 80, lambda i: call("history", rider)["items"])
bench("Painel", 40, lambda i: call("admin/summary", admin)["daily"])
for name in ("http.server.requests", "nodi.trips.active", "nodi.sos.pending", "nodi.payments.pending"):
    path = demo["API"].replace("/api/v1/", "/actuator/metrics/") + name
    req = demo["Request"](path, headers={"Authorization": "Bearer " + admin})
    with demo["client"].open(req, timeout=5) as res:
        metric = json.load(res)
        if metric["name"] != name or not metric["measurements"]:
            raise RuntimeError("Métrica em falta.")
    print(name, "OK")
