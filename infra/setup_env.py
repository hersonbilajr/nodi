"""Create local credentials once. Works on Windows, Linux and macOS."""
import base64
import secrets
from pathlib import Path

target = Path(__file__).resolve().parents[1] / ".env"
try:
    with target.open("x") as output:
        target.chmod(0o600)
        key = base64.b64encode(secrets.token_bytes(32)).decode()
        output.write(f"POSTGRES_PASSWORD={secrets.token_hex(32)}\nJWT_SECRET={key}\n")
except FileExistsError:
    print("A configuração local já existe.")
