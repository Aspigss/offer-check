package cn.offercheck;

import java.util.Map;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HealthController {
    private final JdbcTemplate jdbc;
    private final ApplicationAvailability availability;

    HealthController(JdbcTemplate jdbc, ApplicationAvailability availability) {
        this.jdbc = jdbc;
        this.availability = availability;
    }

    @GetMapping("/api/health")
    Map<String, String> health() {
        if (availability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC) {
            throw new ApiError(503, "正在准备数据库和账号");
        }
        jdbc.queryForObject("SELECT 1", Integer.class);
        return Map.of("service", "offer-check", "status", "UP");
    }
}
