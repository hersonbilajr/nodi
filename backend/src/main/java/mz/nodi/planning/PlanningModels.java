package mz.nodi.planning;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class PlanningModels {
    private PlanningModels() {}

    record Point(
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon
    ) {
        String osrm() { return lon + "," + lat; }
    }
    record Place(String label, Point point) {}
    record Search(List<Place> items, boolean limited) {}
    record Favorite(UUID id, String label, Point point) {}
    record SaveFavorite(@NotBlank @Size(max=100) String label, @NotNull @Valid Point point) {}
    record Rename(@NotBlank @Size(max=100) String label) {}
    record Journey(@NotNull @Valid Point origin, @NotNull @Valid Point destination, @Pattern(regexp="[A-Z0-9_-]{3,20}") String coupon) {}
    record Step(String maneuver, String modifier, String street, int meters) {}
    record Route(int meters, int seconds, List<Point> geometry, List<Step> steps) {}
    record Category(String code, String name) {}
    record Quote(UUID id, String category, String name, long totalCents) {}
    record Estimate(Route route, String currency, Instant expiresAt, List<Quote> quotes) {}
}
