# Mapas e estimativas em Maputo e Matola

## Fluxo da Etapa 2

1. O passageiro define dois pontos no mapa, por pesquisa ou a partir dos favoritos. Ao abrir o planeador, a app tenta obter a partida por GPS. Uma escolha manual tem prioridade sobre uma resposta tardia do GPS. As permissões de localização limitam-se ao uso da app.
2. O cliente aguarda 500 ms após a última alteração e pesquisa a partir de três caracteres. A API filtra resultados do [Photon](https://github.com/komoot/photon) pela área piloto e acrescenta sugestões locais. Se o serviço externo falhar, devolve `limited: true`. Esta alternativa exige acesso à API NODI.
3. A API envia as coordenadas ao [OSRM](https://github.com/Project-OSRM/osrm-backend) local, na ordem longitude, latitude. O perfil automóvel é comum às três categorias e não inclui trânsito em tempo real. O ponto tem de ficar a até 350 m de um segmento acessível. A área piloto é um rectângulo entre 32,32 e 32,77 E e entre 25,72 e 26,08 S. As fronteiras administrativas podem diferir.
4. A zona da partida e a hora de Maputo determinam a tarifa por categoria activa. Ganha a zona com maior prioridade, depois o intervalo horário mais curto e, em caso de empate, o maior identificador de tarifa. O início do intervalo está incluído e o fim excluído. Para atravessar a meia-noite usar dois intervalos.
5. A app mostra o percurso e permite seleccionar uma estimativa válida por cinco minutos. A criação de viagens pertence à Etapa 3.

## Tarifas demonstrativas

Valores em MZN guardados em centavos na tabela fares.

| Categoria | Base | Por km | Por minuto | Mínimo |
|---|---:|---:|---:|---:|
| Nodi Moto | 20 | 10 | 1,50 | 50 |
| Nodi Standard | 40 | 18 | 2,50 | 100 |
| Nodi Conforto | 65 | 24 | 3,50 | 150 |

Multiplica-se a soma da base, quilómetros e minutos pelo multiplicador e aplica-se o mínimo. O cálculo usa metros e segundos, com arredondamento ao centavo mais próximo no fim. Para 5 km e 20 minutos, com multiplicador 1, os totais são 100, 180 e 255 MZN.

## Infraestrutura e dados

O primeiro build descarrega o extracto de [Moçambique da Geofabrik](https://download.geofabrik.de/africa/mozambique.html), recorta a região com margem e prepara o grafo MLD. Para actualizar a rede, executar `docker compose build --no-cache osrm` e `docker compose up -d osrm`. Para um extracto fixo, compilar com `docker compose build --build-arg OSM_PBF_URL=URL_DO_EXTRACTO osrm`. A API aceita OSRM_URL e PHOTON_URL no .env. O Photon público é para pequenos ensaios. Para exploração regular dimensionar uma instância própria ou contratar um serviço com garantia de disponibilidade.

A app usa [OpenFreeMap](https://openfreemap.org/quick_start/) com OpenMapTiles. Pode-se fornecer outro estilo MapLibre por `--dart-define=MAP_STYLE=URL_DO_ESTILO`. O mapa exige acesso aos mosaicos. O ficheiro backend/src/main/resources/places.csv contém 97 nomes e coordenadas de bairros e mercados extraídos do mesmo conjunto de dados. Cada linha contém nome, latitude e longitude, separados por ponto e vírgula. Os dados geográficos são © [colaboradores do OpenStreetMap](https://www.openstreetmap.org/copyright), sob [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/). A licença MIT aplica-se ao código.

## Comparação mensal ilustrativa

Cenário com 1 000 utilizadores móveis activos, 2 000 sessões de pesquisa com quatro consultas e uma selecção cada, 20 000 rotas e 50 000 elementos de matriz. A matriz antecipa o emparelhamento da etapa seguinte. Preços de referência em USD, sem impostos, outros consumos da mesma conta ou descontos contratuais.

| Alternativa | Cálculo de referência | Total mensal |
|---|---|---:|
| MapLibre, OSM, OSRM e Photon próprios | Sem cobrança por chamada de software. Somar máquinas, discos, tráfego de mosaicos, actualizações e operação. | Depende do alojamento |
| [Google Maps Platform](https://developers.google.com/maps/billing-and-pricing/pricing) | SDK móvel e pesquisa dentro das franquias de Autocomplete Requests e Place Details Essentials. Routes Essentials e Matrix Essentials com 10 000 gratuitos por SKU e 5 USD por mil adicionais. | 50 + 200 = 250 USD |
| [Mapbox](https://www.mapbox.com/pricing) | SDK móvel, Directions e Matrix dentro das franquias. Search Box com 500 sessões gratuitas e 3 USD por mil seguintes na tabela de pré-visualização. | 4,50 USD |

As unidades de facturação diferem entre fornecedores. Confirmar cobertura de pesquisa em Moçambique, preços e termos antes de contratar. Para o piloto escolheu-se OSRM por permitir executar o cálculo de rotas na rede local e controlar a actualização dos dados.
