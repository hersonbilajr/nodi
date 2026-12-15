# Identidade
O Nginx entrega a aplicação Vue e encaminha /api para Spring Boot. As apps Flutter usam o mesmo contrato. O serviço de identidade grava utilizadores, papéis, desafios e sessões por JDBC. Flyway é responsável pela evolução do esquema.

Cada novo desafio substitui o anterior numa operação atómica por telefone. A verificação consome uma tentativa dentro da transacção. A quinta tentativa inválida bloqueia o desafio. A rotação de sessão remove o hash do refresh token anterior e cria o seguinte na mesma transacção. O JWT de acesso expira em 15 minutos. Terminar a sessão revoga o refresh token. Um JWT de acesso já emitido conserva a validade até expirar.

O perfil local usa OTP simulado. Não existe envio de SMS nesta versão. Nenhuma entrada pública permite escolher ou promover papéis. As apps mantêm os tokens em memória durante a sessão. Para produção estão previstos TLS no domínio público, fornecedor SMS e armazenamento seguro no dispositivo. Os próximos módulos entram nas etapas de matching, tempo real, pagamentos e administração.

## Planeamento

A app solicita permissão de localização ao abrir o planeador. Envia os dois pontos à API autenticada para calcular a estimativa. O módulo planning consulta o OSRM antes de abrir a transacção. Uma só rota alimenta todas as tarifas. A transacção guarda uma cotação por categoria com o identificador do passageiro, coordenadas, preço, parâmetros e validade. Alterar um ponto invalida a selecção na app. As cotações expiradas permanecem na BD de desenvolvimento. Definir retenção antes de usar dados reais.

O Photon recebe a expressão pesquisada e o rectângulo da área piloto. O servidor de mapas recebe os pedidos de mosaicos. Usar dados fictícios e rever os fornecedores antes de produção. [Fontes, cobertura, tarifas e custos](maps.md).

## Etapa 3 · Emparelhamento

O módulo matching concentra a disponibilidade, a reserva de um motorista e as regras das ofertas. A API obtém a conta a partir do JWT. A criação bloqueia a conta durante a transacção para serializar pedidos concorrentes. Índices únicos impedem mais de uma viagem activa por passageiro, dois motoristas com oferta pendente para a mesma viagem e duas ofertas simultâneas ao mesmo motorista.

O processo de pesquisa lê viagens SEARCHING do PostgreSQL, consulta Redis e OSRM fora da transacção de reserva, depois bloqueia a viagem e o motorista para confirmar a disponibilidade. Uma falha no cálculo mantém a pesquisa para uma nova tentativa dentro do prazo. A aceitação grava a transição e o evento na mesma transacção. O processamento é sequencial nesta versão piloto. A latência do OSRM pode atrasar a emissão da oferta seguinte.

```mermaid
sequenceDiagram
    participant P as Passageiro
    participant API as NODI
    participant G as Redis GEO
    participant R as OSRM
    participant M as Motorista
    P->>API: Cotação e chave de pedido
    API-->>P: Viagem em pesquisa
    M->>API: Posição com data e hora
    API->>G: GEOADD por categoria
    API->>G: GEOSEARCH por raio
    API->>R: Tempos até à partida
    M->>API: Consultar oferta
    API-->>M: Oferta válida por 15 s
    alt Aceite
        M->>API: Aceitar
        P->>API: Consultar viagem
        API-->>P: Motorista e tempo de chegada
    else Recusa ou expiração
        API->>API: Procurar próximo candidato
    end
```

[Regras, parâmetros e critérios de aceitação](matching.md)

## Etapa 4 · Eventos e estado

Os comandos entram pela API autenticada. Uma transacção bloqueia a viagem, identifica o participante e valida o estado anterior. A alteração e o evento são gravados na mesma transacção. O PostgreSQL cria uma notificação por destinatário na tabela live_outbox. O processo Relay publica pequenos avisos em Redis Pub/Sub e cada instância entrega-os à fila STOMP privada do utilizador. As apps recuperam o conteúdo persistido por cursor. O painel de SOS usa a API administrativa.

```mermaid
stateDiagram-v2
    [*] --> REQUESTED
    REQUESTED --> SEARCHING
    SEARCHING --> ACCEPTED
    SEARCHING --> CANCELLED
    ACCEPTED --> DRIVER_ARRIVING
    ACCEPTED --> CANCELLED
    DRIVER_ARRIVING --> ARRIVED
    DRIVER_ARRIVING --> CANCELLED
    ARRIVED --> IN_PROGRESS
    ARRIVED --> CANCELLED
    IN_PROGRESS --> COMPLETED
    COMPLETED --> [*]
    CANCELLED --> [*]
```

O passageiro pode cancelar durante a pesquisa. Após a aceitação, ambos podem cancelar até ao início da corrida. Apenas o motorista atribuído pode avançar para os estados de deslocação e conclusão. Ao terminar, a transacção apaga a partilha e os índices de unicidade permitem reservar outra viagem. [Fluxo de teste e eventos WebSocket](live.md).

## Administração

A [Etapa 6](admin.md) usa o mesmo serviço Spring e a sessão Pinia. A política ADMIN cobre /api/v1/admin. A candidatura usa a identidade autenticada e a consulta pelo candidato só devolve o estado e a justificação. A decisão é transaccional e exige uma revisão pendente. A aprovação cria o perfil de motorista e atribui o papel DRIVER. Os documentos são lidos por pedido autenticado, sem URL pública. O mapa usa consulta periódica para a vista agregada da frota, independente do canal STOMP privado entre participantes. Os relatórios usam a vista driver_ledger e os dias de Maputo.
