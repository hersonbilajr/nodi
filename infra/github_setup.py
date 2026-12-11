"""Run after main, develop, and the CI workflow are present. Requires gh auth."""
import json
import subprocess

REPO = "hersonbilajr/nodi"
OWNER = REPO.split("/")[0]
STAGES = {
    "1. Fundações": ["Monorepo e integração contínua", "Autenticação por OTP e perfis"],
    "2. Mapas": ["Mapa e localização actual", "Pesquisa de destino e favoritos", "Rotas, categorias e estimativas"],
    "3. Matching": ["Pedido idempotente de viagem", "Pesquisa GEO e ofertas em cascata"],
    "4. Tempo real": ["Estados e tracking", "Chat e chamada", "Partilha e SOS", "Cancelamento e reconexão"],
    "5. Pagamentos": ["Dinheiro, M-Pesa e e-Mola", "Ganhos e carteira", "Histórico e avaliações", "Notificações push"],
    "6. Administração": ["Aprovação documental", "Viagens ao vivo", "Tarifas, zonas e cupões", "Denúncias e relatórios"],
    "7. Produção": ["Observabilidade e testes", "Deploy e restauro", "Documentação final e release"],
}

def gh(*args, payload=None):
    cmd = ["gh", *args]
    if payload is not None:
        cmd.extend(["--input", "-"])
    return subprocess.run(cmd, input=json.dumps(payload) if payload is not None else None,
                          text=True, capture_output=False, stdout=subprocess.PIPE, check=True).stdout.strip()

def main():
    projects = json.loads(gh("project", "list", "--owner", OWNER, "--format", "json", "--limit", "500"))["projects"]
    project = next((p for p in projects if p["title"] == "NODI — Desenvolvimento"), None)
    if project is None:
        project = json.loads(gh("project", "create", "--owner", OWNER, "--title", "NODI — Desenvolvimento", "--format", "json"))
    number = str(project["number"])
    gh("project", "link", number, "--owner", OWNER, "--repo", REPO)
    fields = json.loads(gh("project","field-list",number,"--owner",OWNER,"--format","json"))["fields"]
    stage_field = next((f for f in fields if f["name"] == "Etapa"), None)
    if stage_field is None:
        stage_field = json.loads(gh("project","field-create",number,"--owner",OWNER,"--name","Etapa",
            "--data-type","SINGLE_SELECT","--single-select-options",",".join(STAGES),"--format","json"))
    options = {option["name"]: option["id"] for option in stage_field["options"]}
    milestones = json.loads(gh("api", f"repos/{REPO}/milestones?state=all&per_page=100"))
    titles = {m["title"] for m in milestones}
    issues = json.loads(gh("issue","list","--repo",REPO,"--state","all","--limit","500","--json","title,url"))
    urls = {issue["title"]: issue["url"] for issue in issues}
    for stage, features in STAGES.items():
        if stage not in titles:
            gh("api", f"repos/{REPO}/milestones", "-f", f"title={stage}")
        for title in features:
            url = urls.get(title) or gh("issue","create","--repo",REPO,"--title",title,"--body",
                f"Implementar e validar a funcionalidade «{title}» na etapa {stage}.","--milestone",stage)
            item = json.loads(gh("project","item-add",number,"--owner",OWNER,"--url",url,"--format","json"))
            gh("project","item-edit","--id",item["id"],"--project-id",project["id"],
               "--field-id",stage_field["id"],"--single-select-option-id",options[stage])
    gh("api","-X","PUT",f"repos/{REPO}/branches/main/protection",payload={
        "required_status_checks":{"strict": True, "contexts":["backend","admin","flutter (passenger)","flutter (driver)"]},
        "enforce_admins":True,"required_pull_request_reviews":{"required_approving_review_count":0},
        "restrictions":None,"allow_force_pushes":False,"allow_deletions":False})
    gh("api","-X","PATCH",f"repos/{REPO}",payload={"security_and_analysis":{
        "secret_scanning":{"status":"enabled"},"secret_scanning_push_protection":{"status":"enabled"}}})
    gh("api","-X","PUT",f"repos/{REPO}/vulnerability-alerts")
    print("Projecto, issues, protecção de main e segurança configurados.")

if __name__ == "__main__":
    main()
