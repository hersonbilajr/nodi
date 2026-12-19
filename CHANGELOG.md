# Alterações

## v1.1.0 — Hospedagem do piloto

- Painel Vue público com operações simuladas em memória e sem acesso à API.
- Implantação experimental do painel autenticado, Spring Boot, Redis, PostGIS e OSRM no Railway.
- Bloqueio explícito de pedidos e validação de OTP quando o envio de SMS está desactivado.
- [Verificações e limites](docs/railway.md). O piloto não processa pagamentos móveis reais.

## v1.0.0 — Piloto e operação

- Perfis isolados por base, OTP local e adaptador SMS Twilio para produção.
- HTTPS, métricas Micrometer restritas a administradores e verificação dos registos.
- Ensaios de carga, implantação descartável, backup e restauro numa base independente.
- [Guia final, resultados e limitações](docs/release.md). Mobile money continua simulado e SOS é interno.
## v0.6.0 — Administração

- Painel Vue, mapa local de viagens, indicadores e relatórios CSV.
- Candidaturas web, revisão de documentos cifrados e suspensão de novos pedidos.
- Categorias, zonas, tarifas, cupões e tratamento de denúncias.
- [Guia de demonstração](docs/admin.md).

## v0.5.0 — Pagamentos e avaliações

- Confirmação de dinheiro, simulações de M-Pesa e e-Mola e carteira separada por ambiente.
- Histórico, avaliações recíprocas e notificações Android opcionais por FCM.
- [Demonstração e limites](docs/payments.md).

## v0.4.0 — Viagens em tempo real

- Estados até à conclusão, localização com ETA, mapa partilhado pelas apps e comandos idempotentes.
- Notificações STOMP por conta, Redis Pub/Sub, recuperação por cursor e fila de sessão.
- Chat, abertura do telefone, partilha revogável e SOS de demonstração com confirmação no painel.
- Taxa ilustrativa de cancelamento sem débito. Pagamentos previstos na Etapa 5.

## v0.3.0 — Pedidos e emparelhamento

- Pedido por cotação com recuperação de viagem activa após falha de ligação.
- Disponibilidade de motoristas aprovados, pesquisa Redis GEO e ordenação por tempos do OSRM, avaliação e aceitação.
- Ofertas de 15 segundos, recusa, expiração, aceitação e registo de eventos na migração V3.
- Demonstração local com dois motoristas simulados. A Etapa 3 termina na aceitação.

## v0.2.0 — Mapas e estimativas

- Mapa, partida por GPS ou manual, pesquisa com sugestões locais e favoritos por conta.
- Percursos OSRM, distância, duração, instruções e três estimativas em meticais válidas por cinco minutos.
- Migração V2, contratos OpenAPI e testes de preços, isolamento de dados e indisponibilidade da pesquisa.
- O perfil é automóvel para todas as categorias. Os preços são exemplos e o tempo não inclui trânsito em directo.

## v0.1.0 — Fundações

- Autenticação local com OTP limitado, JWT e rotação de sessão.
- Perfis e controlo de acesso para passageiro, motorista e administrador.
- Duas apps Flutter, painel Vue, Compose, migração Flyway e CI.
- Integração de SMS real e operações de viagem ficam para entregas futuras.
