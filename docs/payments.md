# Etapa 5 · Pagamentos e histórico

## Como experimentar no Windows

Usa o PowerShell na raiz com Python 3.9+, Docker Desktop e porta 8080 livre. Escolhe um nome de projecto Compose novo para isolar a base de dados. O SQL de demonstração atribui perfis privilegiados e só deve ser usado localmente.

```powershell
py -3 infra/setup_env.py
docker compose -p nodipay5 up -d --build
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
```

Quando o estado for UP e o OSRM estiver pronto, executa uma vez com a comissão predefinida.

```powershell
docker compose -p nodipay5 cp infra/demo-drivers.sql db:/tmp/demo-drivers.sql
docker compose -p nodipay5 exec -T db psql -U nodi -d nodi -v ON_ERROR_STOP=1 -f /tmp/demo-drivers.sql
py -3 infra/demo-payments.py
```

O teste usa os três OTP permitidos por número em 15 minutos. Para experimentar as apps imediatamente, usa outra base isolada ou espera a janela renovar. Para parar sem apagar dados usa `docker compose -p nodipay5 down`.

## Critérios de aceitação

1. O ensaio termina com «Três viagens, três pagamentos e seis avaliações. Sem duplicados.» Verifica no histórico das [apps](installation.md#apps-flutter) com +258840000001 (passageiro) e +258840000002 (motorista).
2. Após a conclusão de outra viagem, abre **Pagamento e avaliação** ou o ícone de recibo. O passageiro escolhe o método uma única vez. O preço final é o valor acordado na reserva, sem recalcular desvios. Cancelamentos com taxa usam apenas a taxa registada.
3. Em dinheiro, só o motorista atribuído confirma depois de receber. O recibo fica pendente até à confirmação. Actualiza a página do passageiro. A carteira deve mostrar bruto, comissão e ganho líquido. A comissão a entregar não é um segundo pagamento ao motorista.
4. M-Pesa e e-Mola só existem em simulação no perfil local. Escolhe o operador e prime **Simular confirmação**. O simulador autenticado verifica viagem, referência, operador e montante. Não introduzas PIN. Não há ligação a operadores, levantamento, transferência ou cobrança. Fora do perfil local a criação destes pagamentos é recusada. A integração comercial exige contratos, credenciais, validação de callbacks dos operadores e reconciliação antes de usar fundos reais.
5. Cada participante pode atribuir 1 a 5 estrelas uma vez em viagens concluídas. Outra conta não vê o histórico. O histórico apresenta 20 registos por página.
6. Para executar os testes com Docker disponível, entra em backend e corre `.\\mvnw.cmd verify`. MatchingTest verifica permissões, repetições, valor inválido, avaliação duplicada e recusa de ofertas expiradas.

## Contabilidade

Todos os valores da API estão em centavos de MZN. COMMISSION_BPS aceita 0 a 10000, com 1500 (15%) por omissão. A comissão fica fixa na escolha do método e é arredondada ao centavo mais próximo, com meios para cima. O bloqueio da viagem e a chave única impedem duplicação mesmo com duas confirmações concorrentes. A vista driver_ledger inclui apenas pagamentos confirmados. Para 100 MZN em dinheiro o motorista conserva 85 MZN após entregar 15 MZN. O saldo de caixa é -15 MZN. Para 100 MZN simulados o saldo de teste aumenta em 85 MZN. Os dois grupos permanecem separados.

## Firebase Cloud Messaging no Android

Sem credenciais, as apps continuam com STOMP e consulta periódica. Para testar envio real, cria duas apps Android no mesmo projecto Firebase (mz.nodi.passenger e mz.nodi.driver). Coloca o google-services.json de cada uma em apps/passenger/android/app e apps/driver/android/app respectivamente. Mantém o JSON privado da conta de serviço fora do repositório. Activa a API FCM HTTP v1 e concede apenas a permissão de envio. Exemplo de ficheiro Compose adicional, usando um caminho local legível pelo utilizador do contentor.

```yaml
services:
  backend:
    volumes:
      - "${NODI_FCM_FILE}:/run/secrets/fcm.json:ro"
    environment:
      FCM_CREDENTIALS: /run/secrets/fcm.json
```

Define NODI_FCM_FILE para o caminho absoluto, guarda o exemplo como compose.fcm.yaml e usa `docker compose -p nodipay5 -f compose.yaml -f compose.fcm.yaml up -d --build`. Reconstrói as apps. Entra, abre o histórico e toca no sino. Repete após mudança de conta ou renovação do token. O logout tenta remover a associação. Usa dispositivos de teste dedicados.

Coloca a aplicação em segundo plano e provoca uma mudança de estado. O aviso genérico abre a app. A oferta deve ser revalidada no servidor e, passados 15 segundos, a aceitação da oferta expirada devolve 409. Em primeiro plano usa-se a ligação em tempo real. O envio usa uma fila com validade, quatro tentativas no máximo e mensagens sem dados de localização, telefone ou pagamento. O suporte nativo desta versão cobre Android. A entrega em dispositivo físico e a integração APNs para iOS ficam pendentes.
