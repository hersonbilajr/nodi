# SMS e cobrança online

O piloto começa com SMS bloqueado e cobrança móvel desactivada. O painel de demonstração não tem acesso a estes serviços.

## Configurar o Railway

Em nodi → piloto → api → Variables, guardar os valores privados no gestor de segredos. Nunca colocar tokens no chat, no Git ou no Flutter. Utilizar primeiro uma implantação isolada com dados de teste. Não misturar a base de ensaio do fornecedor com a base de cobranças reais.

1. Criar uma [conta Twilio](https://www.twilio.com/try-twilio), confirmar permissões para Moçambique, limites de despesa e remetente autorizado. Consultar [orientações de SMS para Moçambique](https://www.twilio.com/en-us/guidelines/mz/sms). Configurar TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN e TWILIO_FROM (número internacional ou identificador alfanumérico aprovado). Só então definir NODI_SMS_DISABLED=false. O primeiro acesso cria um passageiro. A função ADMIN é atribuída separadamente.
2. Registar a actividade em [PaySuite](https://paysuite.tech/dashboard/register), confirmar aprovação para M-Pesa e e-Mola, taxas, moeda MZN, limites e ambiente da chave. Em produção definir PAYSUITE_TOKEN e só depois NODI_PAYMENTS_ENABLED=true. Consultar a [API](https://paysuite.tech/docs). O servidor aceita links HTTPS de checkout em paysuite.tech. Confirmar o domínio real devolvido pela conta antes de abrir o piloto.
3. Publicar a revisão que inclui V8 e as apps actualizadas. A partir da pasta da app Flutter executar:

```powershell
flutter pub get
flutter run --dart-define=API_BASE=https://api-piloto-c016706e.up.railway.app/api/v1
```

## Ensaio de aceitação

- Pedir código para um telefone autorizado +258. Confirmar que não aparece no ecrã, expira em cinco minutos e só funciona uma vez.
- Numa viagem terminada abrir Histórico, escolher M-Pesa ou e-Mola, conferir montante e abrir o checkout. O PIN só deve ser introduzido no canal oficial do operador.
- POST /api/v1/history/{id}/payment fixa o valor em centavos e o método. POST /api/v1/history/{id}/checkout reutiliza o link da viagem. Se o servidor perder a resposta à criação, procurar no fornecedor a referência UUID sem hífen antes de intervir. Nunca criar uma segunda referência para a mesma viagem.
- O backend consulta o estado no fornecedor periodicamente. O retorno do navegador não liquida a viagem. Actualizar o histórico após a confirmação. Conferir um único lançamento na carteira e o valor líquido. Repetir para o segundo operador. Os movimentos de carteira não executam transferências bancárias ou levantamentos.
- Uma resposta inconclusiva fica pendente. Pagamentos expirados, reembolsos e divergências exigem reconciliação manual. Não aceitar dinheiro enquanto houver uma cobrança móvel por confirmar. Antes de desligar o processamento concluir as verificações pendentes. NODI_PAYMENTS_ENABLED=false suspende também as consultas.

Não efectuar envios ou cobranças comerciais antes da homologação dos dois fluxos e de confirmar os respectivos custos.
