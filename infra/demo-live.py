"""Run a complete demonstration on a fresh local NODI database."""
import runpy
import time
import uuid
from pathlib import Path
from datetime import datetime, timezone

api = runpy.run_path(str(Path(__file__).with_name("demo-match.py")))
call, login = api["call"], api["login"]


def command(token, path, action, **extra):
    return call(path + "/commands", token, {"action": action, "nonce": str(uuid.uuid4()), **extra})


def demo(observer=None):
    passenger = login("+258840000001")
    driver = login("+258840000002")
    admin = login("+258840000004")
    if call("trips/current", passenger).get("trip") or call("drivers/me/dispatch", driver)["trip"]:
        raise RuntimeError("Usa uma base de demonstração nova.")
    if observer:
        observer(passenger)
    quote = call("quotes", passenger, {
        "origin": {"lat": -25.9692, "lon": 32.5732},
        "destination": {"lat": -25.9622, "lon": 32.4589}
    })
    selected = next(q["id"] for q in quote["quotes"] if q["category"] == "STANDARD")
    def gps(path, lon):
        call(path, driver, {"lat": -25.9692, "lon": lon,
             "observedAt": datetime.now(timezone.utc).isoformat()}, "PUT")
    gps("drivers/me/location", 32.574)
    ride = call("trips", passenger, {"quoteId": selected, "requestKey": selected})
    trip = ride["id"]
    path = "live/" + trip
    for _ in range(24):
        offer = call("drivers/me/dispatch", driver)["offer"]
        if offer:
            break
        time.sleep(0.5)
    if not offer:
        raise RuntimeError("Sem oferta. Verifica a disponibilidade do OSRM e do Redis.")
    call("drivers/me/offers/" + offer["id"] + "/accept", driver, {})
    call("drivers/me/location", driver, method="DELETE")
    cursor = command(driver, path, "DRIVER_ARRIVING")["eventId"]
    gps("drivers/me/trips/" + trip + "/location", 32.575)
    command(driver, path, "CHAT", message="Estou perto da entrada.")
    share = call(path + "/share", passenger, {})
    assert call("shared", data=share)["location"] is not None
    call(path + "/share", passenger, method="DELETE")
    try:
        call("shared", data=share)
    except RuntimeError as exc:
        if "HTTP 404" not in str(exc):
            raise
    else:
        raise RuntimeError("A partilha ainda está activa.")
    alert = command(passenger, path, "SOS")["eventId"]
    assert any(item["id"] == alert for item in call("admin/sos", admin)["items"])
    call(f"admin/sos/{alert}/ack", admin, {})
    print("Posição, chat, revogação e SOS de teste confirmados.")
    for action in ["ARRIVED", "IN_PROGRESS", "COMPLETED"]:
        print(command(driver, path, action)["status"])
    replay = call(path + "?after=" + str(cursor), passenger)
    assert replay["status"] == "COMPLETED" and len(replay["events"]) == 6
    assert not call("trips/current", passenger)
    print("Seis eventos recuperados. Viagem concluída.")
    return passenger, driver, trip


if __name__ == "__main__":
    demo()
