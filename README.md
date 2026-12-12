# NODI
![CI](https://github.com/hersonbilajr/nodi/actions/workflows/ci.yml/badge.svg)

Plataforma de transporte a pedido para Maputo e Matola. Na Etapa 3, o passageiro escolhe partida e destino, guarda favoritos, vê a rota e compara três tarifas de teste em MZN. A app permite pedir viagem e consultar a aceitação. Motoristas aprovados podem ficar online, aceitar ou recusar ofertas. A aplicação permite entrar com telefone e OTP de desenvolvimento, editar o perfil e terminar a sessão. Cada utilizador começa como passageiro. A app do motorista usa o mesmo registo de identidade.

![Entrada no painel administrativo](docs/screenshots/admin.png)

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
    Backend --> Redis[(Redis GEO)]
    Backend --> DB[(PostgreSQL e PostGIS)]
```
A API desta versão é REST. [Experimentar um pedido com dois motoristas sem emulador](docs/matching.md).

[Mapas, dados e custos](docs/maps.md) · [Instalação e testes](docs/installation.md) · [Arquitectura](docs/architecture.md) · [ERD](docs/erd.md) · [OpenAPI](docs/api/openapi.yaml) · [Publicação](docs/publication.md)
