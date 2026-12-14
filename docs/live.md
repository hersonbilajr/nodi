# Etapa 4 · Acompanhar uma viagem

## Ensaio rápido no Windows

Usar Python 3.9 ou posterior e Docker Desktop em modo Linux. Abrir o PowerShell na raiz e libertar a porta 8080. Se a instalação anterior estiver activa, parar apenas o projecto correspondente, por exemplo com `docker compose -p nodidemo stop`.

```powershell
git switch main
git pull --ff-only origin main
py -3 infra/setup_env.py
docker compose -p nodilive up --build -d
docker compose -p nodilive ps
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

Aguardar UP antes de continuar. Usar uma base de demonstração separada. O SQL seguinte atribui permissões de administrador e motorista a números fictícios no perfil local com OTP simulado. Nunca o executar numa base real.

```powershell
docker compose -p nodilive cp infra/demo-drivers.sql db:/tmp/demo-drivers.sql
docker compose -p nodilive exec -T db psql -v ON_ERROR_STOP=1 -U nodi -d nodi -f /tmp/demo-drivers.sql
py -3 infra/demo-live.py
```

O script usa a API REST, aceita uma viagem Standard, envia uma posição e uma mensagem, cria e revoga uma partilha e confirma um SOS no painel pela API. Recupera seis eventos posteriores à saída do motorista e confirma COMPLETED. O script confirma o alerta automaticamente. Para observar a recepção manual, usar as apps no ensaio seguinte. Para parar preservando os dados, executar `docker compose -p nodilive down`.

## Testar com os ecrãs

1. Executar as [duas apps em emuladores Android](matching.md#ensaio-pelas-apps) contra o projecto nodilive já iniciado. Usar +258840000001 no passageiro e +258840000002 no motorista. Definir o GPS do motorista em -25.9692, 32.5740. No navegador do computador abrir http://localhost:8080 e entrar com +258840000004. Usar os códigos locais apresentados em cada ecrã.
2. Ficar online no motorista, pedir Standard entre Maputo e Matola e aceitar em 15 segundos. Tocar em **A caminho da partida**. Variar as coordenadas no emulador. A posição azul deve mudar no passageiro e o ETA deve apontar para a partida. Ao iniciar a viagem passa a apontar para o destino. As instruções são uma lista calculada pelo OSRM. A app volta a calcular a rota com novas posições, no máximo uma vez em 30 segundos por estado.
3. Enviar mensagens dos dois lados e abrir **Ligar**. O telefone do outro participante fica visível durante a viagem e a chamada é iniciada pelo marcador do dispositivo. Não há anonimização dos números. Não telefonar para números fictícios.
4. No passageiro copiar a ligação. Esta inclui um segredo no fragmento da URL. Para abrir no computador uma ligação gerada pelo emulador, substituir apenas 10.0.2.2 por 127.0.0.1. Em rede externa configurar `--dart-define=SHARE_BASE=https://dominio-controlado` com um gateway HTTPS acessível. A instalação local só escuta em loopback. Revogar a partilha e confirmar que o navegador deixa de apresentar a localização na consulta seguinte, em cerca de cinco segundos.
5. Enviar um **Alerta SOS** de teste. Confirmar a ocorrência no painel e escolher **Confirmar recepção**. O painel consulta a API a cada quatro segundos. A localização apresentada é a última do motorista, acompanhada da hora. O alerta é interno e não contacta serviços de emergência. A gravação no servidor não garante atendimento humano.
6. Desligar a rede do passageiro, avançar o motorista para **Cheguei** e restabelecer a rede. Conferir a sequência em **Estados da viagem**. Escolher **Iniciar viagem** e **Terminar viagem**. Ambas as contas devem ficar livres e a ligação partilhada deixa de funcionar.
7. Numa segunda viagem, cancelar antes do início. Testar a perda de ligação e voltar a ligar com a app aberta. Confirmar apenas uma transição para CANCELLED e uma única taxa. Depois da partida do motorista ou da chegada, a tarifa de demonstração é 20 MZN se o passageiro cancelar. Nos outros casos é zero. A taxa fica registada e não há débito. Se mudar entre a confirmação e a recepção do comando, é necessária nova confirmação.

## Contrato em tempo real

O endpoint /ws aceita WebSocket com o JWT no cabeçalho HTTP Authorization Bearer durante o upgrade. Após CONNECT STOMP 1.2, subscrever apenas /user/queue/events. As mensagens do servidor contêm tripId e type. Não incluem números, texto de chat ou coordenadas. Usar os [endpoints autenticados](api/openapi.yaml) para comandos e leitura de dados. A fila é privada por conta. O servidor impede SEND e subscrições directas a outras filas.

| Evento STOMP | Acção da app |
|---|---|
| trip.requested | Consultar o pedido |
| trip.offer | Actualizar a oferta do motorista |
| trip.accepted | Abrir o acompanhamento |
| trip.status_changed | Recuperar estados novos |
| driver.location | Obter a última posição e ETA |
| chat.message | Obter as mensagens em falta |
| trip.sos | Actualizar a viagem após registo do alerta |

As notificações podem chegar repetidas ou fora de ordem. A fonte de verdade é GET /api/v1/live/{id}?after=0. Guardar o último id recebido na viagem, repetir com after igual a esse id e continuar enquanto a página tiver 100 eventos. Os identificadores são globais e podem ter intervalos. Cada leitura devolve a posição mais recente com menos de 20 segundos e a lista de eventos ordenada. A app tenta religar o WebSocket após 1, 2, 4, 8, 16 e depois 30 segundos. Enquanto o ecrã está aberto, confirma o estado por REST de seis em seis segundos.

Cada comando usa um nonce UUID único por viagem e autor. A fila local em memória conserva uma operação pendente por viagem na sessão e repete-a com a mesma chave. Fechar o processo ou terminar a sessão pode perder comandos ainda não recebidos. A posição não é reenviada quando envelhece. O SOS é enviado imediatamente e mostra aviso se a entrega não puder ser confirmada. O motorista deve manter o ecrã de viagem aberto para transmitir a posição.

## Limites do piloto

A partilha expira em duas horas, quando é substituída, revogada ou quando a viagem termina. Quem possui o link pode consultar a posição enquanto estiver activo. O servidor guarda apenas o hash do segredo. O mapa externo abre no OpenStreetMap por escolha do destinatário. O chat e os eventos de localização são guardados na base de desenvolvimento. Definir retenção e protecção dos dados antes de usar informação real. Utilizar apenas dados de demonstração nesta versão.
