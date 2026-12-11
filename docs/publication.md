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
