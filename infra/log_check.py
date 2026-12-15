"""Scan test logs from stdin without echoing the matching line or secret."""
import os
import re
import sys

canaries = [os.environ.get(k) for k in
            ("POSTGRES_PASSWORD", "JWT_SECRET", "TWILIO_AUTH_TOKEN", "DOCUMENT_SECRET")]
pattern = re.compile(r"private-test-canary|25884000000\d|Bearer\s+\S+|eyJ[\w-]+\.[\w-]+\.|"
                     r"developmentCode|refreshToken|accessToken|BEGIN PRIVATE KEY|Estou perto da entrada")
lines = 0
for line in sys.stdin:
    lines += 1
    if pattern.search(line) or any(s and len(s) >= 12 and s in line for s in canaries):
        sys.exit(f"Possível dado confidencial na linha {lines}.")
if lines == 0:
    sys.exit("Sem registos para validar.")
print(f"{lines} linhas verificadas. Nenhum marcador detectado.")
