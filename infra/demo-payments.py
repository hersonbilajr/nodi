"""Run on an isolated local database with the default 15% commission."""
import runpy
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor

live = runpy.run_path(str(Path(__file__).with_name("demo-live.py")))
call = live["call"]
totals = {"cash": 0, "simulation": 0}
fees = totals.copy()

for method in ("CASH", "MPESA", "EMOLA"):
    passenger, driver, trip = live["demo"]()
    path = "history/" + trip
    payment = call(path + "/payment", passenger, {"method": method})
    assert not payment["paid"]
    amount = payment["gross"]
    group = "cash" if method == "CASH" else "simulation"
    totals[group] += amount
    fees[group] += (amount * 1500 + 5000) // 10000
    receipt = {key: payment[key] for key in ("reference", "method", "gross")}

    def confirm(_):
        if method == "CASH":
            return call(path + "/cash", driver, {})
        return call(path + "/simulate", passenger, receipt)

    with ThreadPoolExecutor(2) as pool:
        first, second = pool.map(confirm, range(2))
    assert first == second and first["paid"]
    for user in (passenger, driver):
        call(path + "/rating", user, {"stars": 5})
    assert call("history", passenger)["items"][0]["stars"] == 5
    wallet = call("drivers/me/wallet", driver)[group]
    assert wallet["gross"] == totals[group] and wallet["commission"] == fees[group]
    assert wallet["balance"] == (-fees[group] if group == "cash" else totals[group] - fees[group])
    print(method, "OK", wallet)
print("Três viagens, três pagamentos e seis avaliações. Sem duplicados.")
