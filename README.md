# NODI
![CI](https://github.com/hersonbilajr/nodi/actions/workflows/ci.yml/badge.svg)

Plataforma de transporte a pedido para Maputo e Matola. A Etapa 1 permite entrar com telefone e OTP de desenvolvimento, editar o perfil e terminar a sessão. Cada utilizador começa como passageiro. A app do motorista usa o mesmo registo de identidade.

![Entrada no painel administrativo](docs/screenshots/admin.png)

## Arranque local
Na raiz, com Docker Compose e Python 3:
```sh
python infra/setup_env.py
docker compose up --build -d
docker compose ps
```
Abrir http://localhost:8080 e consultar http://localhost:8080/actuator/health. O perfil `local` devolve o OTP ao cliente para testes. Usar apenas dados de teste. O gateway escuta em loopback e o arranque depende de credenciais geradas localmente.

## Arquitectura
```mermaid
flowchart TD
    Passenger[Passageiro Flutter] --> Gateway[Nginx]
    Driver[Motorista Flutter] --> Gateway
    Admin[Vue Admin] --> Gateway
    Gateway --> Backend[Spring Boot]
    Backend --> DB[(PostgreSQL e PostGIS)]
```
O Compose arranca também Redis para a próxima etapa que usar pesquisa geográfica. A API desta versão é REST.

[Instalação e testes](docs/installation.md) · [Arquitectura](docs/architecture.md) · [ERD](docs/erd.md) · [OpenAPI](docs/api/openapi.yaml) · [Publicação](docs/publication.md)
