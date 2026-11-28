package com.guilingo.travel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.guilingo.catalog.LocationView;
import com.guilingo.trip.TripRules;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AmapClientTest {
    @Test
    void translatesWeatherAndTransitAndLeavesUnknownValuesEmpty() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var weatherCalls = new AtomicInteger();
        server.createContext("/v3/weather/weatherInfo", exchange -> {
            weatherCalls.incrementAndGet();
            reply(exchange, """
                    {"status":"1","forecasts":[{"casts":[{"date":"2026-12-05",
                    "dayweather":"多云","nightweather":"小雨","daytemp":"18","nighttemp":"11"}]}]}
                    """);
        });
        server.createContext("/v3/direction/transit/integrated", exchange -> reply(exchange, """
                {"status":"1","route":{"transits":[{"cost":"2.50","duration":"121","walking_distance":"200",
                  "segments":[{"walking":{"distance":"200","steps":[{"polyline":"110.29,25.32;110.30,25.30"}]}},
                   {"bus":{"buslines":[{"distance":"1800","polyline":"110.30,25.30;110.31,25.28"}]}}]}]}}
                """));
        server.createContext("/v3/direction/walking", exchange -> reply(exchange, """
                {"status":"0","info":"DAILY_QUERY_OVER_LIMIT"}
                """));
        server.start();
        try {
            var mapper = new ObjectMapper();
            var client = new AmapClient(mapper, "fixture-key", "http://127.0.0.1:" + server.getAddress().getPort());
            var data = new TravelData(mock(TripRules.class), client, "live").session();
            var weather = data.weather("guilin_urban", "2026-12-05");
            assertEquals("高德天气", weather.getSource());
            assertEquals("多云转小雨", weather.getCondition().getText());
            assertEquals(11, weather.getCondition().getTempMinC());
            assertNull(weather.getCondition().getPrecipProbabilityPercent());
            var missing = data.weather("guilin_urban", "2026-12-30");
            assertEquals("unavailable", missing.getStatus());
            assertNull(missing.getCondition());
            assertEquals(1, weatherCalls.get());

            var from = new LocationView(110.29, 25.32);
            var to = new LocationView(110.31, 25.28);
            var route = data.route(from, to, "transit");
            assertEquals("高德路线", route.leg().getSource());
            assertEquals(3, route.leg().getDurationMinutes());
            assertEquals(2000, route.leg().getDistanceMeters());
            assertEquals(3, route.leg().getPath().size());
            assertEquals(250, route.farePerPersonFen());
            assertEquals("unavailable", data.route(from, to, "walking").leg().getStatus());
        } finally {
            server.stop(0);
        }
    }

    private static void reply(com.sun.net.httpserver.HttpExchange exchange, String body) throws java.io.IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}