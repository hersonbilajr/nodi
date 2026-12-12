package mz.nodi.planning;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import static mz.nodi.planning.PlanningModels.*;

@Service
class MapServices {
    private final RestClient photon;
    private final RestClient osrm;

    private static final List<Place> LOCAL = loadPlaces();

    private static List<Place> loadPlaces() {
        var places = new ArrayList<Place>();
        places.add(new Place("Maputo · centro",new Point(-25.9692,32.5732)));
        places.add(new Place("Matola · centro",new Point(-25.9622,32.4589)));
        try (var input = new BufferedReader(new InputStreamReader(
                MapServices.class.getResourceAsStream("/places.csv"), StandardCharsets.UTF_8))) {
            for (String row : input.lines().toList()) {
                String[] fields = row.split(";");
                places.add(new Place(fields[0],new Point(Double.valueOf(fields[1]),Double.valueOf(fields[2]))));
            }
            return List.copyOf(places);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    MapServices(@Value("${PHOTON_URL:https://photon.komoot.io}") String photonUrl,
                @Value("${OSRM_URL:http://osrm:5000}") String osrmUrl) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(6));
        var builder = RestClient.builder().requestFactory(factory)
            .defaultHeader("User-Agent", "NODI-local/0.2 (github.com/hersonbilajr/nodi)");
        photon = builder.baseUrl(photonUrl).build();
        osrm = builder.baseUrl(osrmUrl).build();
    }

    Search search(String text) {
        var results = new LinkedHashSet<Place>();
        boolean limited = false;
        try {
            JsonNode data = photon.get().uri(u -> u.path("/api/")
                .queryParam("q", "{q}").queryParam("limit", 8)
                .queryParam("bbox", "32.32,-26.08,32.77,-25.72")
                .build(text)).retrieve().body(JsonNode.class);
            if (data == null || !data.path("features").isArray()) {
                limited = true;
            } else {
                for (var feature : data.path("features")) {
                    var p = feature.path("properties");
                    var xy = feature.path("geometry").path("coordinates");
                    if (!validCoordinate(xy)) continue;
                    var point = point(xy);
                    if (!inArea(point)) continue;
                    String label = List.of("name","street","district","city").stream()
                        .map(key -> p.path(key).asText("").strip())
                        .filter(s -> !s.isEmpty()).distinct().collect(Collectors.joining(", "));
                    if (!label.isEmpty()) results.add(new Place(label,point));
                }
            }
        } catch (RestClientException ex) {
            limited = true;
        }
        // Match local OSM names even when the keyboard omits accents.
        String query = normalize(text);
        for (var place : LOCAL) {
            if (normalize(place.label()).contains(query)) results.add(place);
        }
        return new Search(results.stream().limit(12).toList(),limited);
    }

    static boolean inArea(Point p) {
        return p.lat() >= -26.08 && p.lat() <= -25.72 && p.lon() >= 32.32 && p.lon() <= 32.77;
    }

    Route route(Journey trip) {
        if (!inArea(trip.origin()) || !inArea(trip.destination()) || trip.origin().equals(trip.destination())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        }
        String coords = trip.origin().osrm() + ";" + trip.destination().osrm();
        try {
            var data = osrm.get().uri("/route/v1/driving/" + coords
                + "?overview=simplified&geometries=geojson&steps=true&radiuses=350;350")
                .retrieve().onStatus(s -> s.value() == 400, (request,response) -> {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
                }).body(JsonNode.class);
            return parseRoute(data);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    static Route parseRoute(JsonNode data) {
        if (data == null || !"Ok".equals(data.path("code").asText())) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
        var route = data.path("routes").path(0);
        int meters = (int)Math.round(route.path("distance").asDouble());
        int seconds = (int)Math.ceil(route.path("duration").asDouble());
        if (meters <= 0 || seconds <= 0) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        var geometry = new ArrayList<Point>();
        for (var xy : route.path("geometry").path("coordinates")) {
            if (!validCoordinate(xy)) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            geometry.add(point(xy));
        }
        if (geometry.size() < 2) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        var steps = new ArrayList<Step>();
        for (var leg : route.path("legs")) {
            for (var step : leg.path("steps")) {
                var direction = step.path("maneuver");
                steps.add(new Step(direction.path("type").asText(), direction.path("modifier").asText(""),
                    step.path("name").asText(""), (int)Math.round(step.path("distance").asDouble())));
            }
        }
        return new Route(meters, seconds, geometry, steps);
    }

    private static boolean validCoordinate(JsonNode xy) {
        return xy.path(0).isNumber() && xy.path(1).isNumber()
            && Math.abs(xy.get(0).asDouble()) <= 180 && Math.abs(xy.get(1).asDouble()) <= 90;
    }

    private static Point point(JsonNode xy) {
        return new Point(xy.get(1).asDouble(), xy.get(0).asDouble());
    }
}
