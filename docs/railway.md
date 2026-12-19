# NODI no Railway

O ambiente piloto utiliza uma réplica de api e dois serviços privados, db e osrm. Só a porta 8081 de api deve receber um domínio HTTPS. O painel público com dados fictícios continua separado. Não activar o perfil local.

## Configuração

- db usa postgis/postgis:16-3.4 com volume em /var/lib/postgresql/data e PGDATA em /var/lib/postgresql/data/pgdata. POSTGRES_USER e POSTGRES_DB são nodi. Definir POSTGRES_PASSWORD no gestor de variáveis antes da primeira inicialização.
- osrm compila /infra/osrm com os dados de Moçambique. Verificar os registos do processamento do mapa e o acesso de saída do plano.
- api compila infra/Railway.Dockerfile na raiz. O Nginx recebe tráfego na porta 8081, o Java escuta em 127.0.0.1:8080 e o Redis em 127.0.0.1:6379. Redis é volátil. Reinícios perdem posições e ofertas. Usar apenas para testes e manter uma réplica.
- Em api, definir POSTGRES_PASSWORD como referência a ${{db.POSTGRES_PASSWORD}}. Usar duas chaves Base64 distintas de 32 bytes aleatórios ou mais para JWT_SECRET e DOCUMENT_SECRET. Guardar uma cópia segura da chave documental para restauros. Configurar TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN e TWILIO_FROM no gestor de variáveis. Por omissão, o arranque de produção exige estes valores. Para validar apenas a infraestrutura sem Twilio, definir NODI_SMS_DISABLED=true. Esta opção bloqueia os dois endpoints OTP e impede o envio de SMS. Remover a opção apenas depois de configurar o fornecedor. SMS reais podem ter custos. Nunca colocar valores no Git, chat ou logs.

## Validação

Antes de aplicar as alterações, confirmar o volume e as variáveis. Verificar primeiro os serviços privados. Aguardar o estado saudável da API. Associar o domínio à porta 8081. No PowerShell, usar o URL HTTPS fornecido pelo Railway.

```powershell
$base = Read-Host "URL HTTPS sem barra final"
Invoke-RestMethod "$base/actuator/health"
curl.exe -s -o NUL -w "%{http_code}" "$base/actuator/metrics"
Start-Process $base
```

Esperar UP, HTTP 401 sem sessão e formulário de autenticação. Testar SMS apenas com destinatário autorizado e orçamento definido. A saúde do Spring não comprova o cálculo de rotas. Confirmar uma estimativa em Maputo com sessão válida antes de aceitar o piloto.
