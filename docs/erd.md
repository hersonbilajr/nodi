# Modelo aplicado — V1 a V7
```mermaid
erDiagram
    USERS ||--|{ USER_ROLES : possui
    USERS ||--o{ REFRESH_SESSIONS : inicia
    USERS {
        uuid id PK
        varchar phone UK
        varchar display_name
    }
    USER_ROLES {
        uuid user_id PK,FK
        text role PK
    }
    OTP_CHALLENGES {
        varchar phone PK
        uuid id UK
        text code_hash
        timestamptz expires_at
        integer attempts
        boolean consumed
        timestamptz window_start
        integer sends
    }
    REFRESH_SESSIONS {
        text token_hash PK
        uuid user_id FK
        timestamptz expires_at
    }
```
Um desafio pode preceder o primeiro registo. O utilizador e o papel PASSENGER são criados após a primeira verificação válida.

## Planeamento

```mermaid
erDiagram
    USERS ||--o{ FAVORITES : guarda
    USERS ||--o{ QUOTES : consulta
    CATEGORIES ||--o{ FARES : possui
    ZONES ||--o{ FARES : delimita
    FARES ||--o{ QUOTES : fundamenta
    FAVORITES {
        uuid id PK
        uuid user_id FK
        varchar label
        geometry location
    }
    CATEGORIES {
        text code PK
        text name
        boolean enabled
    }
    ZONES {
        int id PK
        geometry boundary
        int priority
    }
    FARES {
        int id PK
        text category FK
        int zone_id FK
        int base_cents
        int km_cents
        int minute_cents
        int minimum_cents
        numeric multiplier
        smallint start_hour
        smallint end_hour
    }
    QUOTES {
        uuid id PK
        uuid user_id FK
        int fare_id FK
        jsonb fare_snapshot
        geometry origin
        geometry destination
        int distance_m
        int duration_s
        bigint total_cents
        timestamptz expires_at
    }
```

## Pedidos e ofertas

```mermaid
erDiagram
    USERS ||--o| DRIVERS : habilita
    CATEGORIES ||--o{ DRIVERS : classifica
    USERS ||--o{ TRIPS : pede
    QUOTES ||--o| TRIPS : origina
    DRIVERS o|--o{ TRIPS : aceita
    TRIPS ||--|{ TRIP_EVENTS : regista
    TRIPS ||--o{ TRIP_OFFERS : gera
    DRIVERS ||--o{ TRIP_OFFERS : recebe
    DRIVERS {
        uuid user_id PK,FK
        text category FK
        boolean approved
        numeric rating
        int offered
        int accepted
    }
    TRIPS {
        uuid id PK
        uuid passenger_id FK
        uuid driver_id FK
        uuid quote_id UK,FK
        uuid request_key
        text status
        timestamptz created_at
    }
    TRIP_OFFERS {
        uuid id PK
        uuid trip_id FK
        uuid driver_id FK
        int eta_seconds
        text status
        timestamptz expires_at
    }
    TRIP_EVENTS {
        bigint id PK
        uuid trip_id FK
        text status
        text reason
        timestamptz created_at
    }
```

## Tempo real

A migração V4 acrescenta cancellation_cents a fares e trips. As tarifas novas ficam incluídas no instantâneo da cotação. A taxa de uma cotação anterior à V4 é zero. A combinação trip_id, actor e nonce é única para comandos.

```mermaid
erDiagram
    TRIPS ||--o| TRIP_SHARES : permite
    TRIPS ||--|{ TRIP_EVENTS : ordena
    USERS o|--o{ TRIP_EVENTS : origina
    TRIP_EVENTS ||--o| SOS_EVENTS : sinaliza
    USERS o|--o{ SOS_EVENTS : confirma
    TRIP_EVENTS {
        bigint id PK
        uuid trip_id FK
        uuid actor FK
        uuid nonce
        text kind
        text status
        text reason
        varchar message
        double lat
        double lon
        timestamptz observed_at
        int eta_seconds
        timestamptz created_at
    }
    SOS_EVENTS {
        bigint event_id PK,FK
        uuid acknowledged_by FK
        timestamptz acknowledged_at
    }
    TRIP_SHARES {
        uuid trip_id PK,FK
        text token_hash UK
        timestamptz expires_at
    }
    LIVE_OUTBOX {
        bigint id PK
        uuid recipient
        uuid trip_id
        text kind
    }
```

## Cobranças e notificações

```mermaid
erDiagram
    TRIPS ||--o| PAYMENTS : liquida
    TRIPS ||--o{ RATINGS : recebe
    USERS ||--o{ RATINGS : escreve
    USERS ||--o{ RATINGS : recebe
    USERS ||--o{ PUSH_DEVICES : regista
    PUSH_DEVICES ||--o{ PUSH_JOBS : recebe
    TRIP_OFFERS o|--o{ PUSH_JOBS : origina
    PAYMENTS {
        uuid trip_id PK,FK
        uuid reference UK
        text method
        bigint gross
        bigint commission
        boolean sandbox
        text provider_id UK
        text checkout_url
        text provider_receipt UK
        timestamptz next_check
        timestamptz paid_at
    }
    RATINGS {
        uuid trip_id PK,FK
        uuid author PK,FK
        uuid recipient FK
        int stars
    }
```

## Administração

```mermaid
erDiagram
    USERS ||--o| VEHICLES : submete
    USERS o|--o{ VEHICLES : analisa
    CATEGORIES ||--o{ VEHICLES : classifica
    VEHICLES ||--|{ DRIVER_DOCUMENTS : inclui
    USERS ||--o{ REPORTS : denuncia
    TRIPS ||--o{ REPORTS : origina
    USERS o|--o{ REPORTS : resolve
    USERS ||--o{ ADMIN_ACTIONS : executa
    PROMOTIONS {
        varchar code PK
        int percent
        boolean enabled
        date until_date
    }
```

O código e a percentagem de desconto são copiados para quotes.fare_snapshot. O utilizador tem o indicador suspended. Cada veículo pertence a uma conta e cada revisão fica identificada por um UUID único.

## Implantação

A tabela deployment_mode guarda uma única linha com o perfil associado à base. As bases do piloto previamente utilizadas permanecem locais.
