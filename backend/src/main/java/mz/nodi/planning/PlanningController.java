package mz.nodi.planning;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static mz.nodi.planning.PlanningModels.*;

@RestController
@RequestMapping("/api/v1")
class PlanningController {
    private final MapServices maps;
    private final Pricing pricing;
    private final JdbcClient db;
    private static final String COLUMNS = "id,label,ST_Y(location) AS lat,ST_X(location) AS lon";
    private static final RowMapper<Favorite> FAVORITE = (r,n) -> new Favorite(
        r.getObject("id", UUID.class),r.getString("label"),new Point(r.getDouble("lat"),r.getDouble("lon")));

    PlanningController(MapServices maps, Pricing pricing, JdbcClient db) {
        this.maps = maps;
        this.pricing = pricing;
        this.db = db;
    }

    @GetMapping("/places/autocomplete")
    Search search(@RequestParam @Size(min=3,max=100) String q) {
        if (q.strip().length() < 3) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return maps.search(q.strip());
    }

    @GetMapping("/categories")
    Map<String,List<Category>> categories() {
        var categories = db.sql("SELECT code,name FROM categories WHERE enabled ORDER BY name")
            .query((r,i) -> new Category(r.getString(1),r.getString(2))).list();
        return Map.of("items",categories);
    }

    @PostMapping("/routes/preview")
    Route preview(@RequestBody @Valid Journey journey) {
        return maps.route(journey);
    }

    @PostMapping("/quotes")
    Estimate quotes(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid Journey journey) {
        // Fetch the route once for all categories before acquiring the transaction.
        return pricing.estimate(UUID.fromString(jwt.getSubject()),journey,maps.route(journey));
    }

    @GetMapping("/me/favorites")
    Map<String,List<Favorite>> favorites(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("items", db.sql("SELECT " + COLUMNS + " FROM favorites WHERE user_id=? ORDER BY label")
            .param(UUID.fromString(jwt.getSubject())).query(FAVORITE).list());
    }

    @PostMapping("/me/favorites")
    Favorite save(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid SaveFavorite input) {
        if (!MapServices.inArea(input.point())) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        return db.sql("""
            INSERT INTO favorites(user_id,label,location)
            VALUES (?,?,ST_SetSRID(ST_MakePoint(?,?),4326))
            ON CONFLICT (user_id, location) DO UPDATE SET label=excluded.label
            RETURNING
            """ + COLUMNS).params(UUID.fromString(jwt.getSubject()),input.label().strip(),
                input.point().lon(),input.point().lat()).query(FAVORITE).single();
    }

    @PatchMapping("/me/favorites/{id}")
    Favorite rename(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody @Valid Rename input) {
        return db.sql("UPDATE favorites SET label=? WHERE user_id=? AND id=? RETURNING " + COLUMNS)
            .params(input.label().strip(),UUID.fromString(jwt.getSubject()),id)
            .query(FAVORITE).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @DeleteMapping("/me/favorites/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        db.sql("DELETE FROM favorites WHERE user_id=? AND id=?").params(UUID.fromString(jwt.getSubject()),id).update();
    }
}
