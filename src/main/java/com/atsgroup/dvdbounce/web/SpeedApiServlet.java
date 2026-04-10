package com.atsgroup.dvdbounce.web;

import com.atsgroup.dvdbounce.sim.BounceSimulator;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;

/**
 * POST /api/speed  { "multiplier": 2.5 }
 * Sets the simulation speed multiplier. Clamped to [SPEED_MIN, SPEED_MAX].
 * Returns the new effective multiplier as JSON.
 */
public class SpeedApiServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final BounceSimulator sim;

    public SpeedApiServlet(BounceSimulator sim) {
        this.sim = sim;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("application/json");
        resp.setHeader("Access-Control-Allow-Origin", "*");

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = MAPPER.readValue(req.getInputStream(), Map.class);
            double multiplier = ((Number) body.get("multiplier")).doubleValue();
            sim.setSpeedMultiplier(multiplier);
            resp.setStatus(HttpServletResponse.SC_OK);
            MAPPER.writeValue(resp.getOutputStream(),
                Map.of("speedMultiplier", sim.getSpeedMultiplier()));
        } catch (Exception e) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            MAPPER.writeValue(resp.getOutputStream(),
                Map.of("error", "Invalid request: " + e.getMessage()));
        }
    }

    @Override
    protected void doOptions(HttpServletRequest req, HttpServletResponse resp) {
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers", "Content-Type");
        resp.setStatus(HttpServletResponse.SC_OK);
    }
}
