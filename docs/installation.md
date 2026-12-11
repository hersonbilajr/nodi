# Instalação e aceitação no Windows
Instalar Docker Desktop com Compose v2 e Python 3. Executar na raiz em PowerShell:
```powershell
py -3 infra/setup_env.py
docker compose config --quiet
docker compose up --build -d
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health
```
No primeiro arranque, aguardar a compilação e migração. Se o gateway responder 502 durante o arranque, consultar `docker compose logs backend` e repetir a consulta de saúde. Para parar preservando os dados, executar `docker compose down`.

## Teste ponta a ponta
```powershell
$api = 'http://localhost:8080/api/v1'
function Send-Nodi($path, $data) {
    Invoke-RestMethod -Method Post -Uri "$api/$path" -ContentType 'application/json' -Body ($data | ConvertTo-Json)
}
$c = Send-Nodi 'auth/otp/request' @{phone='+258840000001'}
$s = Send-Nodi 'auth/otp/verify' @{challengeId=$c.challengeId; code=$c.developmentCode}
$headers = @{Authorization="Bearer $($s.accessToken)"}
Invoke-RestMethod "$api/me" -Headers $headers
Invoke-RestMethod "$api/me" -Method Patch -Headers $headers -ContentType 'application/json' -Body '{"displayName":"Herson"}'
$r = Send-Nodi 'auth/token/refresh' @{refreshToken=$s.refreshToken}
Send-Nodi 'auth/logout' @{refreshToken=$r.refreshToken}
```
Confirmar que o perfil contém PASSENGER e que o nome muda para Herson. Repetir a verificação do mesmo OTP ou reutilizar qualquer um dos refresh tokens anteriores deve devolver 401. Consultar /admin/me ou /drivers/me com o JWT deste passageiro deve devolver 403. O quarto envio em 15 minutos para o mesmo número devolve 429. Cada desafio dura 5 minutos e admite 5 tentativas.

## Testar o painel administrativo
Abrir http://localhost:8080 e entrar com um telefone de teste. Uma conta sem papel administrativo recebe uma recusa. Para testar o acesso autorizado, atribuir o papel exclusivamente na BD local, após criar a conta do exemplo anterior:
```sh
docker compose exec db psql -U nodi -d nodi -c "INSERT INTO user_roles SELECT id,'ADMIN' FROM users WHERE phone='+258840000001' ON CONFLICT DO NOTHING"
```
Pedir um novo código pelo painel e entrar. Para validar o papel DRIVER, aplicar a mesma operação na BD de teste com DRIVER e consultar /drivers/me após uma nova autenticação.

## Apps Flutter
Com Flutter 3.32.8 e um emulador Android em execução, abrir um terminal por app:
```sh
cd apps/passenger
flutter pub get
flutter run --dart-define=API_BASE=http://10.0.2.2:8080/api/v1
```
Repetir em `apps/driver`. Num simulador iOS, em macOS com Xcode, usar o endereço padrão 127.0.0.1. O serviço HTTP é exclusivo do desenvolvimento local. Entrar, editar o nome, confirmar a alteração na outra app com a mesma conta e terminar sessão.

## Verificações de desenvolvimento
Backend com JDK 21 e Docker disponível para Testcontainers:
```powershell
cd backend
.\mvnw.cmd verify
```
Admin com Node 22:
```sh
cd admin
npm ci
npm run lint
npm run build
```
Em cada app: `flutter pub get`, `flutter analyze`, `flutter test`. No pacote partilhado: `flutter pub get` e `flutter analyze`.
