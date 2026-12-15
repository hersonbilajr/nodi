# NODI 1.0.0 · Guia de operação do piloto

O lançamento distribui código para avaliação e implantação controlada. Não existe serviço comercial activo. O projecto não cria um domínio, conta Twilio, conta Firebase nem contratos com operadores. Não publiques o perfil local na Internet. Nunca uses documentos, dados pessoais ou dinheiro reais nos ensaios.

## Instalação a partir de um clone limpo

No Windows, usa Git, Python 3.9 ou superior e Docker Desktop com contentores Linux e Compose 2.39 ou superior. Reserva a porta 8080. Se o projecto já estiver aberto, actualiza a main e usa um nome de projecto Compose que ainda não tenha volumes. No PowerShell, para começar do zero, executa numa pasta sem um directório nodi.

```powershell
git clone --branch v1.0.0 https://github.com/hersonbilajr/nodi.git
Set-Location nodi
py -3 infra/setup_env.py
docker compose -p nodipiloto config --quiet
docker compose -p nodipiloto up --build -d
docker compose -p nodipiloto ps
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

O primeiro build prepara o mapa de Moçambique e requer acesso às imagens e dependências externas. Espera por UP e confirma a disponibilidade de OSRM com `docker compose -p nodipiloto logs osrm`. No primeiro arranque, se o gateway ainda devolver 502, verifica os registos e repete a consulta. Só numa base nova de demonstração, executa uma vez.

```powershell
docker compose -p nodipiloto cp infra/demo-drivers.sql db:/tmp/demo-drivers.sql
docker compose -p nodipiloto exec -T db psql -v ON_ERROR_STOP=1 -U nodi -d nodi -f /tmp/demo-drivers.sql
py -3 infra/demo-admin.py
Start-Process http://127.0.0.1:8080
```

Espera «Relatórios, denúncia, cupão e permissões confirmados.» Entra com +258840000004 e o código indicado no ecrã. Vê [administração](admin.md), [apps Flutter](installation.md#apps-flutter), [viagem completa](live.md) e [pagamentos](payments.md). Os ensaios partilham limites de três OTP por conta em 15 minutos. Para repetir, espera a janela renovar ou usa um novo projecto isolado. Para parar sem remover os dados, usa `docker compose -p nodipiloto down`.

## Métricas, registos e carga

O gateway disponibiliza /actuator/health sem detalhes. A leitura de /actuator/metrics e /actuator/metrics/{name} exige JWT ADMIN. Usa um cliente autenticado e mantém o token fora de URLs, capturas e histórico da consola. O formato é JSON Micrometer. Uma recolha a cada 30 segundos permite detectar atrasos. Não há um serviço externo de alertas configurado.

| Nome | Interpretação |
| --- | --- |
| http.server.requests | Volume e duração dos pedidos, filtráveis por método, rota e estado HTTP |
| nodi.trips.active | Viagens ainda abertas |
| nodi.payments.pending | Pagamentos sem confirmação |
| nodi.sos.pending | Alertas de teste por confirmar |
| nodi.sample.epoch | Instante Unix da amostra, actualizada a cada 15 segundos |

Verifica a conectividade com a BD se a amostra não avançar durante um minuto. Investiga estados 5xx persistentes antes de aumentar capacidade. Os logs ECS do backend omitem a pilha e os detalhes de validação. O gateway desactiva o registo de acessos. O verificador procura padrões específicos e não certifica a ausência de todos os dados pessoais.

Numa janela nova de OTP, sem tráfego externo e com as três categorias iniciais, executa o ensaio local limitado a oito clientes. O ensaio cria e cancela uma viagem. Não o ejecutes em produção.

```powershell
py -3 infra/load.py
docker compose -p nodipiloto logs --no-color backend gateway | py -3 infra/log_check.py
```

### Resultados medidos

Execução local no clone limpo com Java 21, PostGIS sobre PostgreSQL 17, Redis e OSRM regional. O cliente acedeu directamente ao backend. Não houve falhas nos 312 pedidos medidos. Os pedidos de preparação e verificação não entram no total. O p95 é o tempo abaixo do qual terminaram pelo menos 95% dos pedidos da série. Estes valores não estimam a capacidade de produção.

| Série | Pedidos | p95 |
| --- | ---: | ---: |
| Cotações | 40 | 137,2 ms |
| Pedido repetido com a mesma chave | 32 | 39,4 ms |
| Estado da viagem | 120 | 22,4 ms |
| Histórico | 80 | 17,2 ms |
| Resumo administrativo | 40 | 20,8 ms |

As repetições devolveram um único ID. O verificador pesquisou 43 linhas do backend sem encontrar os marcadores. O ensaio automatizado em GitHub Actions usa uma resposta de rota determinística para testar a integração Docker sem descarregar o mapa regional. Usa contas fictícias, credenciais efémeras e um certificado de teste para localhost.

O ensaio em contentores verificou o acesso local, a recuperação de 25 tabelas numa base nova e a saúde por HTTPS com certificado efémero de localhost. A leitura de métricas sem sessão recebeu HTTP 401. Não houve utilização de credenciais comerciais nem envio de SMS.

## Cópias e restauro

Os ficheiros não são cifrados pelo script. Usa armazenamento cifrado, com permissões restritas, fora do repositório. Conserva separadamente as chaves necessárias aos documentos. Copia o arquivo e o resumo SHA-256 para um destino protegido. Um resumo ao lado do ficheiro detecta corrupção acidental, sem garantir a origem de arquivos externos. Restaura apenas cópias de confiança.

```powershell
$stamp = Get-Date -Format yyyyMMdd-HHmmss
py -3 infra/recovery.py backup "backups/$stamp.dump" --project nodipiloto
py -3 infra/recovery.py restore "backups/$stamp.dump" --project nodipiloto
```

O restauro gera outra base com nome nodi_restore seguido de um identificador. Falha se o resumo divergir. Não sobrescreve nem substitui a base activa. Para ensaiar a equivalência integral de dados persistentes num ambiente de teste pequeno e sem escritas, usa um nome novo.

```powershell
py -3 infra/recovery.py drill "backups/ensaio-$stamp.dump" --project nodipiloto
```

O ensaio comparou 25 tabelas na versão 7 do esquema, incluindo identidade, viagens, documentos, pagamentos e migrações. Exclui as filas transitórias live_outbox e push_jobs e a referência espacial do PostGIS. Uma cópia corrompida foi recusada antes da criação da base. O Redis não faz parte do backup. Após recuperação, os motoristas devem reenviar a posição.

Em caso de incidente, interrompe as escritas, identifica o último arquivo íntegro e restaura para uma base isolada. Usa o mesmo perfil e a chave original dos documentos. Antes da mudança, valida o esquema e os totais, invalida sessões e desafios antigos e revê as filas para não reenviar avisos. Para apontar para a base recuperada, muda DATABASE_URL no ambiente de implantação e recria o backend. Confirma saúde, login e totais antes de reabrir o acesso. Mantém o volume original para reversão. Não uses `down -v` em ambientes com dados a preservar.

## Implantação HTTPS em servidor próprio

Usa um projecto e volume novos. O modo da base é fixado no primeiro arranque. O perfil production rejeita uma base local, chaves de documentos e JWT iguais, segredos ausentes ou perfis misturados. A configuração de teste não deve ser reutilizada. A imagem do gateway só publica a porta 443 com a sobreposição de produção.

1. Configura o domínio e a entrada TCP 443. Cria um directório TLS_DIR com fullchain.pem e privkey.pem legíveis pelo gateway. Define um processo de renovação e reinício do gateway.
2. Injecta POSTGRES_PASSWORD, JWT_SECRET e DOCUMENT_SECRET. As duas últimas devem ser independentes e geradas com pelo menos 32 bytes aleatórios em Base64. Mantém o material fora do Git. Usa o gestor de segredos do servidor ou GitHub Environment Secrets para uma implantação autorizada. Não imprimas a configuração resolvida.
3. Define TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN e TWILIO_FROM com um remetente autorizado. O adaptador de [mensagens Twilio](https://www.twilio.com/docs/messaging/api/message-resource) aceita destinos do piloto +25882 a +25887. Não envia o código ao cliente em produção. É preciso validar entrega e custos com o fornecedor antes de aceitar utilizadores.
4. Para FCM, segue [o guia de notificações](payments.md). Compila as apps com API_BASE em HTTPS terminado em /api/v1 e SHARE_BASE no domínio do gateway. Configura a assinatura de distribuição fora do repositório.
5. No servidor, com os segredos injectados e o perfil adequado, valida e sobe os serviços.

```bash
docker compose -p nodiservidor -f compose.yaml -f compose.production.yaml config --quiet
docker compose -p nodiservidor -f compose.yaml -f compose.production.yaml up -d --build
docker compose -p nodiservidor -f compose.yaml -f compose.production.yaml ps
```

Confirma o certificado no domínio, estado UP e resposta 401 às métricas sem sessão. O primeiro administrador exige atribuição manual pelo responsável da BD depois de confirmar a identidade da conta. Não executes scripts demo nem uses o perfil local nesse servidor. Para as cópias usa --production --project nodiservidor. Para reverter a aplicação, fixa a versão anterior e usa uma cópia anterior compatível quando houver migrações incompatíveis. Evita aplicar uma versão antiga sobre um esquema posterior sem testar.

## Condições pendentes para utilização comercial

M-Pesa e e-Mola estão simulados apenas no perfil local. A versão não processa transacções comerciais de mobile money nem levantamentos. O SOS regista um alerta interno. Faltam homologação dos operadores, validação de SMS e notificações em dispositivos, suporte push iOS, política de retenção de dados, testes de cobertura de rede e revisão de segurança independente. A fila móvel da sessão não sobrevive ao encerramento do processo. A publicação GitHub não fornece alojamento do serviço.
