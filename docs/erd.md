# Modelo aplicado — V1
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
