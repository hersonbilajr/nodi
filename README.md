# NODI
![CI](https://github.com/hersonbilajr/nodi/actions/workflows/ci.yml/badge.svg)

**v1.1.0 · Etapa 8** · [Experimentar o painel](https://nodi-maputo.bluechasm128.chatgpt.site) com dados fictícios. Recarregar a página repõe os dados iniciais.

O [piloto no Railway](https://api-piloto-c016706e.up.railway.app) usa uma base separada. O início de sessão por SMS está desactivado. O [estado da API](https://api-piloto-c016706e.up.railway.app/actuator/health) indica se o backend está disponível. O alojamento experimental é temporário.

[Compilar a demonstração](docs/hosting.md) · [Configurar o Railway](docs/railway.md)

**Execução local** — [Instalação limpa, métricas, HTTPS e recuperação](docs/release.md). A aplicação funciona em ambiente de demonstração. Pagamentos electrónicos e SOS continuam limitados ao teste.

Plataforma de transporte a pedido para Maputo e Matola. O passageiro escolhe partida e destino, guarda favoritos, vê a rota e compara três tarifas de teste em MZN. As apps acompanham a viagem desde o pedido até à conclusão, com mapa, chat, contacto, partilha revogável e alertas no painel de demonstração. Motoristas aprovados podem ficar online, aceitar ou recusar ofertas. A aplicação permite entrar com telefone e OTP de desenvolvimento, editar o perfil e terminar a sessão. Cada utilizador começa como passageiro. A app do motorista usa o mesmo registo de identidade.

**Etapa 6** · [Painel, candidaturas e ensaio local](docs/admin.md). Gestão de utilizadores, preços, zonas, cupões, denúncias e relatórios CSV.

**Etapa 5** · [Histórico, pagamentos e notificações Android](docs/payments.md). Dinheiro com confirmação manual e simulações locais de M-Pesa e e-Mola. Não há cobranças electrónicas reais.

![Painel de operações com GPS simulado](docs/screenshots/operations.png)

## Arranque local
Na raiz, com Docker Compose e Python 3:
```sh
python infra/setup_env.py
docker compose up --build -d
docker compose ps
```
A primeira compilação do OSRM descarrega o mapa de Moçambique e prepara a região piloto. Para ver o mapa, executar a [app do passageiro](docs/installation.md#apps-flutter) num emulador.

Abrir http://localhost:8080 e consultar http://localhost:8080/actuator/health. O perfil `local` devolve o OTP ao cliente para testes. Usar apenas dados de teste. O gateway escuta em loopback e o arranque depende de credenciais geradas localmente.

## Arquitectura
```mermaid
flowchart TD
    Passenger[Passageiro Flutter] --> Gateway[Nginx]
    Driver[Motorista Flutter] --> Gateway
    Admin[Vue Admin] --> Gateway
    Gateway --> Backend[Spring Boot]
    Passenger --> Tiles[OpenFreeMap]
    Backend --> OSRM[OSRM local]
    Backend --> Photon[Photon]
    Backend --> Redis[(Redis GEO e Pub/Sub)]
    Backend --> DB[(PostgreSQL e PostGIS)]
```
Os comandos usam REST e as notificações usam WebSocket com STOMP. [Testar uma viagem completa](docs/live.md). [Experimentar um pedido com dois motoristas sem emulador](docs/matching.md).

[Mapas, dados e custos](docs/maps.md) · [Instalação e testes](docs/installation.md) · [Arquitectura](docs/architecture.md) · [ERD](docs/erd.md) · [OpenAPI](docs/api/openapi.yaml) · [Publicação](docs/publication.md)
