# Etapa 3 · Pedidos de viagem e emparelhamento

## Demonstração sem emuladores no Windows

Usar Docker Desktop com contentores Linux, Python 3.9 ou posterior e a porta 8080 livre. Executar na pasta do projecto em PowerShell. A opção -p cria uma base local separada. Se a instalação habitual estiver a ocupar a porta 8080, pará-la primeiro com `docker compose stop`.

```powershell
py -3 infra/setup_env.py
docker compose -p nodidemo up --build -d
docker compose -p nodidemo ps
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

Esperar pelo estado UP. Se o gateway responder 502, consultar `docker compose -p nodidemo logs backend osrm` e aguardar a conclusão do arranque. Preparar duas contas de demonstração exclusivamente neste ambiente local e executar o ensaio.

```powershell
docker compose -p nodidemo cp infra/demo-drivers.sql db:/tmp/demo-drivers.sql
docker compose -p nodidemo exec -T db psql -v ON_ERROR_STOP=1 -U nodi -d nodi -f /tmp/demo-drivers.sql
py -3 infra/demo-match.py
```

O script utiliza o OTP de desenvolvimento, duas posições simuladas e uma cotação Standard entre os centros de Maputo e Matola. Envia o mesmo pedido duas vezes, verifica o identificador, mantém as posições actualizadas, não responde à primeira oferta e aceita a segunda. O passageiro deve receber ACCEPTED. O limite de resposta é de 15 segundos no servidor. Os instantes apresentados pelo cliente dependem do intervalo entre consultas.

Parar com `docker compose -p nodidemo down`. Os dados permanecem no volume local. Esta entrega termina na aceitação, pelo que as contas ficam associadas à viagem. Para repetir com dados novos, usar outro nome de projecto em todos os comandos Docker, por exemplo nodidemo2. O erro 403 indica que se deve verificar a aprovação e renovar a sessão. O erro 429 indica excesso de tentativas de OTP. Aguardar a renovação da janela de 15 minutos.

## Ensaio pelas apps

Usar o mesmo arranque e SQL acima, numa base nova, sem executar o script Python. Com dois emuladores em execução, encontrar os respectivos IDs com `flutter devices`. Substituir os IDs dos exemplos pelos apresentados no terminal. Abrir um terminal por aplicação, a partir da raiz.

```powershell
Set-Location apps/driver
flutter pub get
flutter run -d emulator-5554 --dart-define=API_BASE=http://10.0.2.2:8080/api/v1
```

```powershell
Set-Location apps/passenger
flutter pub get
flutter run -d emulator-5556 --dart-define=API_BASE=http://10.0.2.2:8080/api/v1
```

1. No emulador do motorista, definir latitude -25.9692 e longitude 32.5740. Entrar com +258840000002 e o código local. Activar a disponibilidade, autorizar o GPS e verificar o estado Online. Manter o ecrã aberto. Para testar a passagem de oferta usar uma segunda instância do motorista com +258840000003 na longitude 32.5790.
2. Na app do passageiro usar +258840000001. Escolher Maputo · centro e Matola · centro, calcular a estimativa, escolher Nodi Standard e tocar em **Pedir viagem**. As duas contas de demonstração são Standard.
3. Verificar que apenas um motorista recebe a oferta. Recusar ou deixar expirar. O outro motorista deve recebê-la se estiver disponível e tiver uma posição recente. Aceitar e confirmar o nome e o tempo estimado no passageiro.
4. Reabrir o planeador ou a disponibilidade e confirmar a recuperação da viagem aceite. As operações de seguir o motorista, cancelar manualmente, iniciar e terminar a corrida pertencem à Etapa 4.
5. Num ensaio independente, deixar os motoristas offline. O pedido deve passar a CANCELLED com motivo NO_DRIVER após o limite de pesquisa. Uma posição sem renovação perde validade em 20 segundos.

## Critérios e configuração

- Só uma conta com papel DRIVER e registo aprovado na tabela drivers pode enviar posição ou responder a uma oferta. A aprovação administrativa por documentos está prevista para a Etapa 6.
- A app Android solicita GPS de quatro em quatro segundos com notificação em primeiro plano. O sistema pode atrasar as leituras. No iOS depende das actualizações de localização durante o uso. Sair do ecrã desliga a disponibilidade. O servidor não reenvia posições antigas e ignora actualizações fora de ordem.
- Redis GEOADD guarda a última posição por categoria. GEOSEARCH consulta o raio configurado e exclui posições antigas com uma operação Lua atómica. A limpeza física é feita durante as pesquisas. O PostgreSQL guarda o histórico dos pedidos e das ofertas.
- A API considera até 32 motoristas elegíveis próximos. O OSRM estima segundos por estrada de cada posição até à partida. Pontuação em segundos equivalentes = ETA + 30 × (5 − avaliação) + 60 × (1 − taxa). A taxa é (aceites + 1) / (ofertas + 1). Ganha o menor resultado, com desempate pelo UUID. Os pesos são parâmetros de ensaio definidos no código. A avaliação inicial é 5.
- A configuração inicial usa MATCH_RADIUS_KM=5 e MATCH_TOP_N=3. Editar o .env e recriar o backend para alterar. O servidor recalcula a ordem entre ofertas, exclui participantes já contactados e limita novas propostas aos primeiros 60 segundos. Uma oferta já emitida conserva os seus 15 segundos.
- O cliente consulta o estado a cada dois segundos por REST. Uma oferta pode já ter consumido parte da janela quando aparece. O relógio da base de dados determina a validade. Activar a sincronização automática da hora nos dispositivos.
- O pedido usa POST /api/v1/trips com quoteId e requestKey em UUID. A app reutiliza o UUID da cotação como chave. O mesmo par na mesma conta devolve a viagem original, mesmo após expirar a cotação. Outra cotação com a mesma chave dá 409. A consulta GET /api/v1/trips/current recupera o pedido quando a resposta se perde.
- Executar os testes do backend com `cd backend` e `.\mvnw.cmd verify` com Docker activo. Os testes usam PostgreSQL/PostGIS e Redis em Testcontainers, com matriz HTTP simulada. Variáveis NODI_TEST_DB e NODI_TEST_REDIS_PORT só devem referenciar serviços locais descartáveis, porque os testes alteram dados e limpam chaves de teste.
