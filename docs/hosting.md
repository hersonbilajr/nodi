# Etapa 8 · Painel web

[Abrir a demonstração](https://hersonbilajr.github.io/nodi/)

O site público usa os componentes Vue do painel com um adaptador em memória. Não recebe dados reais. A simulação de GPS interpola pontos e não calcula rotas. Não introduzas documentos nem informações pessoais. Cada separador começa com uma cópia independente.

## Reproduzir com Node 22 na raiz

```powershell
Set-Location admin
npm ci
npx vite build --config vite.demo.mjs
npx vite preview
```

Abre o endereço apresentado. Confirma três viagens simuladas e muda para 30 dias. Suspende Ana M. em Utilizadores, volta ao mesmo separador e confirma a suspensão. Recarrega a página e verifica que a suspensão desapareceu. Exporta o CSV em Relatórios.

Publica apenas o dist produzido por esse comando num domínio isolado. O build normal continua a exigir autenticação. O GitHub Actions publica a demonstração quando há alterações em admin/ ou no fluxo pages.yml na main. Para reproduzir a compilação do Pages, acrescenta --base /nodi/ ao comando de build.

## Git para reproduzir numa cópia de desenvolvimento com os novos ficheiros

```powershell
git switch -c feature/etapa-8-painel-publico develop
git add admin/demo.mjs admin/vite.demo.mjs docs/hosting.md
git commit -m "feat: publish isolated administrative demo"
git push -u origin feature/etapa-8-painel-publico
gh pr create --base develop --head feature/etapa-8-painel-publico --title "feat: publish isolated administrative demo" --body-file docs/hosting.md
```

O piloto foi implantado a 17 de Dezembro de 2026. O Railway confirmou o formulário de acesso, o estado UP, a recusa de métricas sem sessão e uma rota de Maputo. A autenticação por SMS permanece desactivada. Ver [configuração e testes](railway.md). O domínio depende do crédito experimental. Os comandos abaixo documentam a publicação a partir da raiz após integração em main. Se a versão já existir, não recriar a tag.

```powershell
git switch main
git pull --ff-only origin main
git tag -a v1.1.0 -m "NODI 1.1.0"
git push origin v1.1.0
gh release create v1.1.0 --verify-tag --generate-notes
```
