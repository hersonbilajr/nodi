"""Exercise the local NODI API with two simulated drivers. Python 3.9+."""
import json
import time
from datetime import datetime, timezone
from urllib.request import Request, build_opener, ProxyHandler
from urllib.error import HTTPError

API = "http://127.0.0.1:8080/api/v1/"
client = build_opener(ProxyHandler({}))


def call(path, token=None, data=None, method=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None if data is None else json.dumps(data).encode()
    req = Request(API + path, body, headers, method=method)
    try:
        with client.open(req, timeout=12) as response:
            return json.loads(response.read() or b"{}")
    except HTTPError as error:
        raise RuntimeError(f"{path} devolveu HTTP {error.code}. Consulta docs/matching.md.") from None


def login(phone):
    challenge = call("auth/otp/request", data={"phone": phone})
    if not challenge.get("developmentCode"):
        raise RuntimeError("Este ensaio requer o perfil local.")
    return call("auth/otp/verify", data={
        "challengeId": challenge["challengeId"], "code": challenge["developmentCode"]
    })["accessToken"]


def demo():
    rider = login("+258840000001")
    if call("trips/current", rider).get("trip"):
        raise RuntimeError("Já existe uma viagem activa. Usa uma base de demonstração nova.")
    drivers = [login("+258840000002"), login("+258840000003")]
    for driver in drivers:
        state = call("drivers/me/dispatch", driver)
        if state["trip"] or state["offer"] or state["online"]:
            raise RuntimeError("Motorista ocupado. Usa uma base de demonstração isolada.")
    estimate = call("quotes", rider, {
        "origin": {"lat": -25.9692, "lon": 32.5732},
        "destination": {"lat": -25.9622, "lon": 32.4589}
    })
    quote = next(q for q in estimate["quotes"] if q["category"] == "STANDARD")
    payload = {"quoteId": quote["id"], "requestKey": quote["id"]}

    def pulse():
        for index, token in enumerate(drivers):
            call("drivers/me/location", token, {
                "lat": -25.9692, "lon": 32.574 + index * 0.005,
                "observedAt": datetime.now(timezone.utc).isoformat()
            }, "PUT")

    seen = set()
    try:
        pulse()
        start = time.monotonic()
        trip = call("trips", rider, payload)
        if call("trips", rider, payload)["id"] != trip["id"]:
            raise RuntimeError("O pedido repetido criou outra viagem.")
        print("Pedido repetido com sucesso. Uma única viagem.", flush=True)
        next_ping = start + 4
        while time.monotonic() - start < 40:
            if time.monotonic() >= next_ping:
                pulse()
                next_ping = time.monotonic() + 4
            for index, token in enumerate(drivers):
                offer = call("drivers/me/dispatch", token)["offer"]
                if not offer or index in seen:
                    continue
                seen.add(index)
                print(f"{time.monotonic()-start:.1f} s · Oferta ao motorista {index+1}", flush=True)
                if len(seen) == 2:
                    call(f"drivers/me/offers/{offer['id']}/accept", token, {})
                    current = call("trips/current", rider)["trip"]
                    if current["id"] != trip["id"] or current["status"] != "ACCEPTED":
                        raise RuntimeError("Não foi possível confirmar a aceitação.")
                    price = f"{current['totalCents']/100:.2f}".replace(".", ",")
                    print(f"Viagem aceite por {current['driverName']} · {price} MZN")
                    return
            time.sleep(0.5)
        raise RuntimeError("Não chegaram duas ofertas. Verifica OSRM, Redis e os dados de teste.")
    finally:
        for token in drivers:
            call("drivers/me/location", token, method="DELETE")


if __name__ == "__main__":
    demo()
