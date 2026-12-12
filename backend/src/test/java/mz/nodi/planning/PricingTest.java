package mz.nodi.planning;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class PricingTest {
    @Test void minimumDistanceTimeAndRounding() {
        var fare = new Pricing.Fare(1,"MOTO","Nodi Moto",2000,1000,150,5000,BigDecimal.ONE,"{}");
        assertEquals(5000,fare.total(100,30));
        assertEquals(10000,fare.total(5000,1200));
        assertEquals(10003,fare.total(5000,1201));
        var peak = new Pricing.Fare(2,"MOTO","Nodi Moto",2000,1000,150,5000,new BigDecimal("1.25"),"{}");
        assertEquals(12500,peak.total(5000,1200));
    }

    @Test void longitudeIsFirstInGeoJsonAndOsrm() throws Exception {
        var json = new ObjectMapper();
        var route = MapServices.parseRoute(json.readTree("""
            {"code":"Ok","routes":[{"distance":1890.4,"duration":110.2,
              "geometry":{"coordinates":[[32.5,-25.9],[32.6,-25.95]]},
              "legs":[{"steps":[{"name":"Centro","distance":12,"maneuver":{"type":"depart"}}]}]}]}
            """));
        assertEquals("32.5,-25.9",route.geometry().getFirst().osrm());
        assertEquals(111,route.seconds());
        assertEquals("depart",route.steps().getFirst().maneuver());
        assertThrows(ResponseStatusException.class, () -> MapServices.parseRoute(json.readTree("{}")));
    }
}
