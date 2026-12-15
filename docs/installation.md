# Instalação e aceitação no Windows
Para a versão 1.0.0, começa pelo [guia de operação e instalação limpa](release.md).

Para a Etapa 4, começar pelo [ensaio de viagem completa](live.md). O guia indica como testar no Windows sem emuladores e com as duas apps.

Para a Etapa 3, consultar o [ensaio com dois motoristas](matching.md) antes de iniciar o Compose.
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

## Etapa 2 no VS Code

Com Git, VS Code, Docker Desktop, Python 3, Flutter 3.32.8 e emulador Android instalados, clonar uma única vez em PowerShell.

```powershell
git clone https://github.com/hersonbilajr/nodi.git
Set-Location nodi
code .
```

Se já tiveres o projecto, abre a pasta nodi e actualiza a cópia local com as tuas alterações guardadas.

```powershell
git switch main
git pull --ff-only origin main
```

Executa os comandos de arranque no início deste guia. O primeiro build do OSRM descarrega cerca de 245 MB de dados além das imagens e dependências. O tamanho varia com a actualização do mapa. Verifica `docker compose logs osrm backend` se o serviço demorar. Abre um emulador e segue a secção Apps Flutter. Se solicitado pelo Android Studio, instala o NDK 28.1.13356709. A página web na porta 8080 é o painel administrativo.

### Critérios de aceitação

- Entrar na app do passageiro com um número de teste e o código local. Confirmar que aparece **Planear viagem**.
- No emulador, definir a posição GPS em latitude -25.9692 e longitude 32.5732. Autorizar o acesso ao abrir o planeador. Confirmar a posição indicada e usar o ícone de localização para actualizar. Repetir com permissão recusada e confirmar que a pesquisa e o toque no mapa continuam disponíveis.
- Escolher **Maputo · centro** como partida e **Matola · centro** como destino através da pesquisa. Guardar um ponto com a estrela, voltar a abrir a pesquisa vazia, escolher o favorito e depois removê-lo.
- Tocar em **Calcular estimativa**. Verificar o traçado, distância, duração e três categorias em MZN. Tocar em **Ver percurso** e confirmar as instruções. Seleccionar outra categoria e confirmar a mudança de selecção.
- Alterar um ponto e confirmar que os preços anteriores desaparecem. Voltar a calcular e esperar cinco minutos. A app deve solicitar novo cálculo.
- Escolher um ponto fora da região e confirmar que nenhum preço é apresentado.

### Teste da API sem emulador

Executar após obter $headers no exemplo de autenticação, antes de terminar a sessão.

```powershell
$journey = @{
    origin = @{lat=-25.9692; lon=32.5732}
    destination = @{lat=-25.9622; lon=32.4589}
} | ConvertTo-Json
$estimate = Invoke-RestMethod "$api/quotes" -Method Post -Headers $headers -ContentType 'application/json' -Body $journey
$estimate.route | Select-Object meters,seconds
$estimate.quotes | Select-Object name,@{Name='MZN';Expression={$_.totalCents / 100}}
```

Num ensaio com OSRM 5.27.1 obtiveram-se 14 519 m e 913 s. As estimativas foram 188,02 MZN, 339,38 MZN e 466,71 MZN. Os valores podem mudar com novos dados rodoviários.
