package com.guilingo.config;

import com.guilingo.common.ApiException;
import com.guilingo.common.ApiSuccess;
import com.guilingo.common.Ids;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
class HealthController {
    private final JdbcTemplate jdbc;

    HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/health")
    ApiSuccess<Map<String, String>> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
        } catch (org.springframework.dao.DataAccessException error) {
            throw new ApiException(503, "UPSTREAM_UNAVAILABLE", "数据库暂不可用", true, null);
        }
        return new ApiSuccess<>(Ids.requestId(), Map.of("status", "ready"), List.of());
    }
}
