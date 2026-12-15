# Publicação da Etapa 1
Executar em Git Bash na pasta extraída do ZIP, com Git e GitHub CLI instalados. A sequência parte de um arquivo de fontes sem directório .git. O commit vazio permite que a implementação seja revista na primeira PR.

```bash
gh auth login
gh auth refresh -s project -s workflow
git init -b main
git commit --allow-empty -m "chore: initialise NODI repository"
gh repo create hersonbilajr/nodi --public --description "Plataforma de mobilidade para Maputo e Matola"
git remote add origin https://github.com/hersonbilajr/nodi.git
git push -u origin main
git switch -c develop
git push -u origin develop
git switch -c feature/etapa-1-fundacoes
git add .
git update-index --chmod=+x backend/mvnw
git commit -m "feat: implement identity and monorepo foundations"
git push -u origin feature/etapa-1-fundacoes
gh pr create --base develop --head feature/etapa-1-fundacoes --title "feat: fundações do NODI" --body "Autenticação, perfis, duas apps, painel, base de dados e CI."
gh pr checks feature/etapa-1-fundacoes --watch
gh pr merge feature/etapa-1-fundacoes --merge
gh pr create --base main --head develop --title "release: NODI v0.1.0" --body "Entrega da Etapa 1. Notas em CHANGELOG.md."
gh pr checks develop --watch
gh pr merge develop --merge
git switch main
git pull --ff-only origin main
python infra/github_setup.py
git tag -a v0.1.0 -m "NODI v0.1.0 — Fundações"
git push origin v0.1.0
gh release create v0.1.0 --verify-tag --title "NODI v0.1.0 — Fundações" --notes-file CHANGELOG.md
```

Se o repositório vazio já foi criado no site, omitir apenas `gh repo create`. Confirmar que é a conta e o repositório correctos antes do primeiro push. Executar cada merge depois da aprovação das verificações. A configuração usa permissões de administração no repositório e de escrita no GitHub Projects. O script reaproveita o projecto, os milestones e as issues com os mesmos títulos. No GitHub Projects, escolher o layout Board e agrupar pela coluna Etapa para visualizar as sete fases.

## Etapa 2

Sequência equivalente em Git Bash para reproduzir a publicação a partir da Etapa 1, com GitHub CLI autenticado. Usar apenas antes da publicação. Uma tag existente deve ser preservada.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-2-mapas
git merge --ff-only origin/main
# Aplicar os ficheiros da Etapa 2 nesta branch
git add .env.example apps/passenger backend compose.yaml packages/nodi_shared/lib/nodi_shared.dart infra/osrm
git commit -m "feat: plan passenger routes and estimate fares in Maputo and Matola"
git add README.md CHANGELOG.md docs
git commit -m "docs: describe stage two setup, contracts and mapping costs"
git push -u origin feature/etapa-2-mapas
gh pr create --base develop --head feature/etapa-2-mapas --title "feat: mapas, favoritos e estimativas de viagem" --body "Refs #3, #4, #5"
gh pr checks feature/etapa-2-mapas --watch && gh pr merge feature/etapa-2-mapas --merge
gh pr create --base main --head develop --title "chore: release NODI v0.2.0" --body "Closes #3, closes #4, closes #5."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v0.2.0 -m "NODI v0.2.0 — Mapas e estimativas"
git push origin v0.2.0
gh release create v0.2.0 --verify-tag --title "NODI v0.2.0 — Mapas e estimativas" --notes "Planeamento no mapa, GPS, pesquisa, favoritos, OSRM e três tarifas demonstrativas em MZN."
```

## Etapa 3

Comandos equivalentes para publicar a partir da Etapa 2 em Git Bash, com GitHub CLI autenticado. Preservar as tags existentes e executar cada merge apenas com a CI aprovada.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-3-matching
git merge --ff-only origin/main
# Aplicar a implementação da Etapa 3
git add .env.example apps/driver apps/passenger backend compose.yaml packages/nodi_shared/lib/nodi_shared.dart infra/demo-drivers.sql
git commit -m "feat: match idempotent trip requests with available drivers"
git add README.md CHANGELOG.md docs infra/demo-match.py
git commit -m "docs: document matching and add a local two-driver demo"
git push -u origin feature/etapa-3-matching
gh pr create --base develop --head feature/etapa-3-matching --title "feat: pedidos de viagem e ofertas em cascata" --body "Refs #6, #7"
gh pr checks feature/etapa-3-matching --watch && gh pr merge feature/etapa-3-matching --merge
gh pr create --base main --head develop --title "chore: release NODI v0.3.0" --body "Closes #6, closes #7."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v0.3.0 -m "NODI v0.3.0 — Pedidos e emparelhamento"
git push origin v0.3.0
gh release create v0.3.0 --verify-tag --title "NODI v0.3.0 — Pedidos e emparelhamento" --notes "Pedidos idempotentes, Redis GEO, ETA por estrada e ofertas em cascata de 15 segundos."
```

## Etapa 4

Sequência equivalente em Git Bash para publicar a partir da Etapa 3 com GitHub CLI autenticado. Preservar as tags já publicadas. Aguardar cada conjunto de verificações antes da integração.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-4-tempo-real
git merge --ff-only origin/main
# Aplicar a implementação da Etapa 4
git add admin/src apps/driver apps/passenger backend packages/nodi_shared infra/demo-live.py infra/demo-drivers.sql infra/nginx.conf
git commit -m "feat: implement real-time trips, chat, sharing and SOS"
git add README.md CHANGELOG.md docs
git commit -m "docs: document live trip events, recovery and acceptance tests"
git push -u origin feature/etapa-4-tempo-real
gh pr create --base develop --head feature/etapa-4-tempo-real --title "feat: acompanhamento em tempo real e comunicação na viagem" --body "Refs #8, #9, #10, #11"
gh pr checks feature/etapa-4-tempo-real --watch && gh pr merge feature/etapa-4-tempo-real --merge
gh pr create --base main --head develop --title "chore: release NODI v0.4.0" --body "Closes #8, closes #9, closes #10, closes #11."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v0.4.0 -m "NODI v0.4.0 — Viagens em tempo real"
git push origin v0.4.0
gh release create v0.4.0 --verify-tag --title "NODI v0.4.0 — Viagens em tempo real" --notes "Estados, acompanhamento, chat, partilha revogável e alertas de demonstração."
```

## Etapa 5

Sequência equivalente em Git Bash para publicar a partir da Etapa 4 com GitHub CLI autenticado. Preservar as tags já publicadas. Aguardar cada conjunto de verificações antes da integração.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-5-pagamentos
git merge --ff-only origin/main
# Aplicar a implementação da Etapa 5
git add .env.example apps backend compose.yaml infra/demo-live.py infra/demo-payments.py packages/nodi_shared
git commit -m "feat: settle trips, reconcile earnings and add ratings and Android push"
git add README.md CHANGELOG.md docs
git commit -m "docs: document settlement, history and FCM"
git push -u origin feature/etapa-5-pagamentos
gh pr create --base develop --head feature/etapa-5-pagamentos --title "feat: pagamentos e avaliações" --body "Refs #12, #13, #14, #15"
gh pr checks feature/etapa-5-pagamentos --watch && gh pr merge feature/etapa-5-pagamentos --merge
gh pr create --base main --head develop --title "chore: release NODI v0.5.0" --body "Closes #12, closes #13, closes #14, closes #15."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v0.5.0 -m "NODI v0.5.0 — Pagamentos e avaliações"
git push origin v0.5.0
gh release create v0.5.0 --verify-tag --title "NODI v0.5.0 — Pagamentos e avaliações" --notes "Dinheiro, simulação de M-Pesa e e-Mola, ganhos, avaliações e FCM Android."
```

## Etapa 6

Sequência equivalente em Git Bash para publicar a partir da Etapa 5 com GitHub CLI autenticado. Preservar as tags já publicadas. Aguardar cada conjunto de verificações antes da integração.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-6-administracao
git merge --ff-only origin/main
# Aplicar a implementação da Etapa 6
git add admin/src apps backend infra/demo-admin.py infra/nginx.conf packages
git commit -m "feat: implement operations dashboard, document review, pricing rules and reports"
git add README.md CHANGELOG.md docs
git commit -m "docs: document administration and acceptance tests"
git push -u origin feature/etapa-6-administracao
gh pr create --base develop --head feature/etapa-6-administracao --title "feat: painel de administração" --body "Refs #16, #17, #18, #19"
gh pr checks feature/etapa-6-administracao --watch && gh pr merge feature/etapa-6-administracao --merge
gh pr create --base main --head develop --title "chore: release NODI v0.6.0" --body "Closes #16, closes #17, closes #18, closes #19."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v0.6.0 -m "NODI v0.6.0 — Administração"
git push origin v0.6.0
gh release create v0.6.0 --verify-tag --title "NODI v0.6.0 — Administração" --notes "Painel administrativo, mapa, candidaturas, tarifas, denúncias e relatórios."
```

## Etapa 7

Sequência equivalente a partir da v0.6.0 em Git Bash com GitHub CLI autenticado. Os comandos reproduzem o fluxo de desenvolvimento. Não recries uma versão já publicada.

```bash
git fetch origin --tags
git switch develop
git pull --ff-only origin develop
git switch -c feature/etapa-7-lancamento
git merge --ff-only origin/main
# Aplicar os ficheiros da Etapa 7
git add .dockerignore .gitignore .env.example .github/workflows/ci.yml admin apps backend compose.production.yaml infra
git commit -m "feat: isolate production, protect metrics and rehearse HTTPS deployment and recovery"
git add README.md CHANGELOG.md SECURITY.md docs
git commit -m "docs: publish pilot operations guide and release notes"
git push -u origin feature/etapa-7-lancamento
gh pr create --base develop --head feature/etapa-7-lancamento --title "feat: operação e restauro do piloto" --body "Refs #20, #21, #22"
gh pr checks feature/etapa-7-lancamento --watch && gh pr merge feature/etapa-7-lancamento --merge
gh pr create --base main --head develop --title "chore: release NODI v1.0.0" --body "Closes #20, closes #21, closes #22."
gh pr checks develop --watch && gh pr merge develop --merge
git switch main
git pull --ff-only origin main
git tag -a v1.0.0 -m "NODI v1.0.0 — Piloto de Maputo e Matola"
git push origin v1.0.0
gh release create v1.0.0 --verify-tag --title "NODI v1.0.0 — Piloto de Maputo e Matola" --notes "Piloto com HTTPS, métricas e recuperação. Pagamentos electrónicos simulados e SOS interno. Guia em docs/release.md."
```
