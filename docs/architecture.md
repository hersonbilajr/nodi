# Identidade
O Nginx entrega a aplicação Vue e encaminha /api para Spring Boot. As apps Flutter usam o mesmo contrato. O serviço de identidade grava utilizadores, papéis, desafios e sessões por JDBC. Flyway é responsável pela evolução do esquema.

Cada novo desafio substitui o anterior numa operação atómica por telefone. A verificação consome uma tentativa dentro da transacção. A quinta tentativa inválida bloqueia o desafio. A rotação de sessão remove o hash do refresh token anterior e cria o seguinte na mesma transacção. O JWT de acesso expira em 15 minutos. Terminar a sessão revoga o refresh token. Um JWT de acesso já emitido conserva a validade até expirar.

O perfil local usa OTP simulado. Não existe envio de SMS nesta versão. Nenhuma entrada pública permite escolher ou promover papéis. As apps mantêm os tokens em memória durante a sessão. Para produção estão previstos TLS no domínio público, fornecedor SMS e armazenamento seguro no dispositivo. Os próximos módulos entram nas etapas de matching, tempo real, pagamentos e administração.

## Planeamento

A app solicita permissão de localização ao abrir o planeador. Envia os dois pontos à API autenticada para calcular a estimativa. O módulo planning consulta o OSRM antes de abrir a transacção. Uma só rota alimenta todas as tarifas. A transacção guarda uma cotação por categoria com o identificador do passageiro, coordenadas, preço, parâmetros e validade. Alterar um ponto invalida a selecção na app. As cotações expiradas permanecem na BD de desenvolvimento. Definir retenção antes de usar dados reais.

O Photon recebe a expressão pesquisada e o rectângulo da área piloto. O servidor de mapas recebe os pedidos de mosaicos. Usar dados fictícios e rever os fornecedores antes de produção. [Fontes, cobertura, tarifas e custos](maps.md).
