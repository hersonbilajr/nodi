package mz.nodi.matching;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class RoadTimes {
    private final RestClient client;
    RoadTimes(@Value("${OSRM_URL:http://osrm:5000}") String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    Map<UUID,Integer> matrix(List<Proximity.Position> points,double lon,double lat) {
        var path = new StringJoiner(";");
        for (var p:points) path.add(p.lon()+","+p.lat());
        path.add(lon+","+lat);
        var data = client.get().uri("/table/v1/driving/"+path+"?destinations="+points.size()).retrieve().body(JsonNode.class);
        if (data==null || !data.path("durations").isArray()) throw new IllegalStateException("Invalid ETA matrix");
        var result = new HashMap<UUID,Integer>();
        for (int i=0;i<points.size();i++) {
            // An isolated GPS point must not invalidate the other drivers in the matrix.
            if (data.path("sources").path(i).path("distance").asDouble()>350) continue;
            var value = data.path("durations").path(i).path(0);
            if (value.isNumber() && value.asDouble()>=0)
                result.put(points.get(i).id(),(int)Math.ceil(value.asDouble()));
        }
        return result;
    }
}
