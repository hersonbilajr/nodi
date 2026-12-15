"""Run once on a fresh local demo DB seeded with demo-drivers.sql."""
from pathlib import Path
import runpy
from datetime import date, timedelta

live = runpy.run_path(str(Path(__file__).with_name("demo-live.py")))
call = live["call"]
passenger, driver, trip = live["demo"]()
admin = live["login"]("+258840000004")
history = "history/" + trip
gross = call(history + "/payment", passenger, {"method": "CASH"})["gross"]
call(history + "/cash", driver, {})
call(history + "/report", passenger, {"message": "Exemplo de teste · objecto esquecido"})
report = call("admin/reports", admin)["items"][0]
assert report["trip_id"] == trip
call("admin/reports/" + report["id"], admin, {"resolution": "Objecto devolvido na simulação."})
assert call("admin/reports", admin)["items"][0]["handled_by"]
days = call("admin/summary", admin)["daily"]
assert sum(d["gross"] for d in days) == gross
assert all(d["fee"] + d["net"] == d["gross"] for d in days)
settings = call("admin/settings", admin)
assert settings["zones"] and settings["fares"]
call("admin/promotions", admin, {"code": "MAPUTO10", "percent": 10, "enabled": True,
                               "expires": str(date.today() + timedelta(days=5))})
journey = {"origin": {"lat": -25.9692, "lon": 32.5732}, "destination": {"lat": -25.9622, "lon": 32.4589}}
quotes = call("quotes", passenger, dict(journey, coupon="MAPUTO10"))["quotes"]
assert next(q["totalCents"] for q in quotes if q["category"] == "STANDARD") == (gross * 90 + 50) // 100
assert call("history", passenger)["items"][0]["gross"] == gross
for path in ["admin/live", "admin/applications", "admin/summary", "admin/users"]:
    try:
        call(path, passenger)
    except RuntimeError as e:
        assert "HTTP 403" in str(e)
    else:
        raise AssertionError(path)
print("Relatórios, denúncia, cupão e permissões confirmados.")
