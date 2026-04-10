package com.atsgroup.dvdbounce.web;

import com.atsgroup.dvdbounce.sim.BounceSimulator;
import com.atsgroup.dvdbounce.sim.SimSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** GET /api/state — returns a JSON snapshot of the current simulation state. */
public class StateApiServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final BounceSimulator sim;

    public StateApiServlet(BounceSimulator sim) {
        this.sim = sim;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        SimSnapshot s = sim.getSnapshot();

        Map<String, Object> data = new LinkedHashMap<>();
        // Position
        data.put("logoX",       s.logoX);
        data.put("logoY",       s.logoY);
        data.put("velocityX",   s.velocityX);
        data.put("velocityY",   s.velocityY);
        // Counters
        data.put("totalBounces",  s.totalBounces);
        data.put("cornerHits",    s.cornerHits);
        data.put("hitsTop",       s.hitsTop);
        data.put("hitsBottom",    s.hitsBottom);
        data.put("hitsLeft",      s.hitsLeft);
        data.put("hitsRight",     s.hitsRight);
        // Derived
        data.put("bounceRate",       round2(s.bounceRate));
        data.put("cornerHitRatio",   round2(sim.getCornerHitRatio()));
        data.put("uptimeMs",         s.uptimeMs);
        // Canvas info (for the JS client)
        data.put("speedMultiplier", round2(sim.getSpeedMultiplier()));
        data.put("speedMin",        BounceSimulator.SPEED_MIN);
        data.put("speedMax",        BounceSimulator.SPEED_MAX);
        data.put("canvasW", BounceSimulator.CANVAS_W);
        data.put("canvasH", BounceSimulator.CANVAS_H);
        data.put("logoW",   BounceSimulator.LOGO_W);
        data.put("logoH",   BounceSimulator.LOGO_H);

        resp.setContentType("application/json");
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setStatus(HttpServletResponse.SC_OK);
        MAPPER.writeValue(resp.getOutputStream(), data);
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
