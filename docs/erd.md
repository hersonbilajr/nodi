# Modelo aplicado — V1 a V3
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
