FROM debian:bookworm-slim AS extract
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl osmium-tool && rm -rf /var/lib/apt/lists/*
WORKDIR /data
ARG OSM_PBF_URL=https://download.geofabrik.de/africa/mozambique-latest.osm.pbf
RUN curl --fail --location --retry 3 "$OSM_PBF_URL" -o mz.osm.pbf \
    && osmium extract -b 32.25,-26.15,32.85,-25.65 mz.osm.pbf -o maputo.osm.pbf \
    && rm mz.osm.pbf

FROM ghcr.io/project-osrm/osrm-backend:v5.27.1
WORKDIR /data
COPY --from=extract /data/maputo.osm.pbf .
RUN osrm-extract -p /opt/car.lua maputo.osm.pbf \
    && osrm-partition maputo.osrm \
    && osrm-customize maputo.osrm
ENTRYPOINT ["osrm-routed","--algorithm","mld","--verbosity","WARNING","/data/maputo.osrm"]
