# Segurança do NODI

Para uma vulnerabilidade usa a opção de comunicação privada em Security no GitHub se estiver activa ou contacta o responsável do repositório em privado. Não publiques dados de passageiros, localizações, identificadores, tokens ou provas com segredos em issues públicas. Inclui a versão, impacto, condições de reprodução e um exemplo com dados sintéticos.

O perfil local é exclusivo para desenvolvimento em loopback. A versão 1.0.0 é um piloto. Para implantação consulta [os limites e requisitos](docs/release.md). Nunca coloques certificados privados, contas de serviço, arquivos de dados ou chaves nas imagens ou no Git. Em caso de exposição revoga os acessos afectados, preserva registos sanitizados e coordena a rotação. A substituição de DOCUMENT_SECRET requer recifrar os documentos com a chave anterior.
