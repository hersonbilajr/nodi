# Etapa 6 · Administração

![Painel com uma viagem de teste](screenshots/operations.png)

## Executar no PowerShell

Usa Docker Desktop e Python 3.9+ com a porta 8080 livre. O nome nodiadmin6 cria um ambiente isolado na primeira execução. Para não alterar dados existentes, usa este ensaio apenas numa base nova de demonstração. O script SQL aprova condutores fictícios e cria uma conta administrativa de teste.

```powershell
git switch main
git pull --ff-only origin main
py -3 infra/setup_env.py
docker compose -p nodiadmin6 up --build -d
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

Espera pela resposta UP e pelo processamento do mapa em `docker compose -p nodiadmin6 logs osrm`. Depois executa uma vez.

```powershell
docker compose -p nodiadmin6 cp infra/demo-drivers.sql db:/tmp/demo-drivers.sql
docker compose -p nodiadmin6 exec -T db psql -U nodi -d nodi -v ON_ERROR_STOP=1 -f /tmp/demo-drivers.sql
py -3 infra/demo-admin.py
Start-Process http://127.0.0.1:8080
```

O ensaio termina com «Relatórios, denúncia, cupão e permissões confirmados.» Consome dois dos três pedidos de OTP permitidos por número em 15 minutos para o administrador. Entra com +258840000004 e o código de desenvolvimento apresentado. Mantém a sessão aberta. Para parar sem apagar a base usa `docker compose -p nodiadmin6 down`.

## Verificações manuais

1. **Visão geral** mostra o número de pedidos concluídos e cancelados por dia de criação. Os movimentos são agregados pelo dia de pagamento em África/Maputo. Em Relatórios escolhe 7, 30 ou 90 dias, incluindo hoje. Confere no CSV que dinheiro menos comissão é igual ao ganho líquido. A simulação é apresentada à parte. Cancelamentos pagos também contam como receitas.
2. **Utilizadores** permite procurar por nome ou telefone. Suspender impede novos pedidos e novas aceitações, mantendo o acesso ao histórico e à conclusão de viagens iniciadas. Administradores estão excluídos desta acção.
3. Em outra janela abre [Candidatura](http://127.0.0.1:8080/#candidatura) com +258840000009. Usa uma matrícula fictícia como ABC-111-MP e quatro JPEG de teste até 1 MiB e 8 megapíxeis cada. Não envies dados pessoais nem documentos reais. A candidatura é um formulário web responsivo. No painel abre Candidaturas, verifica as imagens, justifica e aprova ou recusa. Uma recusa permite nova submissão. Após aprovação, volta a entrar na app do motorista. O candidato não pode aprovar a própria candidatura. Apenas administradores independentes podem abrir os ficheiros pendentes.
4. **Viagens ao vivo** consulta o servidor a cada quatro segundos. Selecciona uma viagem enquanto o motorista transmite GPS. A lista indica a hora da última leitura. Os pontos representam partida, destino e última posição conhecida, sem previsão do trajecto. Para acompanhar com calma usa as [duas apps](installation.md#apps-flutter) ou inicia outra viagem de teste após a janela de OTP. A visão geral actualiza automaticamente o mapa e o SOS. Usa Actualizar para os totais.
5. **Tarifas e zonas** permite editar categorias, zonas rectangulares, tarifas e cupões. A zona de maior prioridade prevalece na partida. Dentro da mesma prioridade prevalece o menor intervalo horário e depois o ID mais recente. O intervalo inclui o início e exclui o fim. Alterar a combinação de categoria, zona ou hora inicial grava uma regra nessa combinação. Os preços da interface estão em MZN e a API recebe centavos. Os códigos devem ser maiúsculos. Aplica MAPUTO10 na app do passageiro e compara o resultado com uma estimativa sem cupão. O desconto reutilizável incide depois do mínimo, até ao fim do dia indicado. Alterações de preço não recalculam cotações guardadas. Desactivar uma categoria impede novas reservas nessa categoria.
6. Em **Histórico** numa das apps, denuncia uma viagem terminada. Apenas participantes podem denunciar uma vez por viagem. No painel regista as medidas tomadas. A resolução guarda o administrador e a data. Uma segunda resolução é recusada.
7. Executa `npm ci`, `npm run lint` e `npm run build` na pasta admin. Na pasta backend usa `.\\mvnw.cmd verify` com Java 21 e Docker.

## Limites e dados

O perfil local mostra o OTP na página e não deve ser exposto na Internet. As imagens são convertidas novamente para JPEG, cifradas com AES-GCM e associadas à revisão e ao tipo. Para o piloto local a chave deriva do segredo JWT. O backend também aceita DOCUMENT_SECRET separado em Base64. Mantém o segredo estável para não perder o acesso. O registo das decisões e leituras fica em admin_actions. A retenção, a rotação de chaves e a validação documental oficial exigem definição antes da produção. O SOS continua a ser uma simulação interna.

No painel, o mapa regional é um SVG local com vias principais e costa simplificadas, para dispensar pedidos de mosaicos e funcionar sem WebGL. As apps mantêm MapLibre. Dados cartográficos de [© OpenStreetMap contributors](https://www.openstreetmap.org/copyright) sob [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). A base derivada está disponível em [roads.ts](../admin/src/roads.ts) sob a mesma licença. As coordenadas inteiras são x = (longitude − 32,32) × 2000 e y = (−25,72 − latitude) × 2222. Esta licença dos dados cartográficos é independente da licença MIT do código.
