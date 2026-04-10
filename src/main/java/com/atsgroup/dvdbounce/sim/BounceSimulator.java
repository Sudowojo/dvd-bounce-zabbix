package com.atsgroup.dvdbounce.sim;

import com.atsgroup.dvdbounce.db.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Simulates the DVD logo bouncing inside a virtual canvas.
 *
 * Canvas: 800 x 600 virtual pixels.
 * Logo:   200 x 100 virtual pixels.
 * Ticks at 30 fps (≈33 ms per tick) — fast enough to feel live.
 *
 * Metrics exposed:
 *   totalBounces         — all wall hits ever
 *   edgeHits[TOP/BOTTOM/LEFT/RIGHT] — per-wall hit counts
 *   cornerHits           — perfect corner fits (logo snaps exactly to a corner)
 *   bounceRate           — bounces per second (sliding 10-second window)
 *   logoVelocityX/Y      — current dx/dy in px/tick
 *   simulationUptimeMs   — ms since simulation started this session
 */
public class BounceSimulator {

    private static final Logger log = LoggerFactory.getLogger(BounceSimulator.class);

    // Canvas / logo dimensions (virtual pixels)
    public static final int CANVAS_W = 800;
    public static final int CANVAS_H = 600;
    public static final int LOGO_W   = 200;
    public static final int LOGO_H   = 100;

    // Physics
    private static final int    TICK_MS       = 33;   // ~30 fps
    private static final double SPEED         = 4.0;  // base pixels per tick (magnitude)
    public  static final double SPEED_MIN     = 0.25; // slider minimum (quarter speed)
    public  static final double SPEED_MAX     = 10.0; // slider maximum (10x)
    // Angle is randomized at startup — see randomizeVelocity()

    // Speed multiplier — adjusted live by the UI slider (1.0 = default)
    private volatile double speedMultiplier = 1.0;

    // Position (top-left corner of the logo)
    private double x;
    private double y;
    private double dx;
    private double dy;

    // Counters — persisted to DB on shutdown / loaded on startup
    private final AtomicLong totalBounces  = new AtomicLong(0);
    private final AtomicLong cornerHits    = new AtomicLong(0);
    private final AtomicLong hitsTop       = new AtomicLong(0);
    private final AtomicLong hitsBottom    = new AtomicLong(0);
    private final AtomicLong hitsLeft      = new AtomicLong(0);
    private final AtomicLong hitsRight     = new AtomicLong(0);

    // Bounce rate: timestamp ring buffer (last 10 s)
    private final long[] bounceTimestamps = new long[1000];
    private int bounceHead = 0;

    private Instant startTime;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "bounce-sim");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> tickTask;

    private final DatabaseManager db;

    // Snapshot for non-blocking reads by web/JMX threads
    private final AtomicReference<SimSnapshot> snapshot = new AtomicReference<>(SimSnapshot.ZERO);

    public BounceSimulator(DatabaseManager db) {
        this.db = db;
    }

    public void start() {
        // Load persisted counters from DB
        SimState saved = db.loadState();
        totalBounces.set(saved.totalBounces);
        cornerHits.set(saved.cornerHits);
        hitsTop.set(saved.hitsTop);
        hitsBottom.set(saved.hitsBottom);
        hitsLeft.set(saved.hitsLeft);
        hitsRight.set(saved.hitsRight);

        // Random starting position anywhere in the canvas interior
        Random rng = new Random();
        x  = rng.nextInt(CANVAS_W - LOGO_W);
        y  = rng.nextInt(CANVAS_H - LOGO_H);
        randomizeVelocity(rng);
        startTime = Instant.now();

        tickTask = scheduler.scheduleAtFixedRate(this::tick, 0, TICK_MS, TimeUnit.MILLISECONDS);
        log.info("BounceSimulator started. Loaded state: totalBounces={}", saved.totalBounces);
    }

    /**
     * Pick a random angle that is NOT close to 0°, 45°, or 90° — those produce
     * degenerate periodic paths (horizontal, diagonal, vertical).
     * We also avoid angles whose tan is a simple rational, which would cause
     * the trajectory to repeat and revisit the same corners.
     *
     * Strategy: pick a random angle in degrees from a set of "safe" ranges,
     * then convert to dx/dy at a fixed speed magnitude.
     */
    private void randomizeVelocity(Random rng) {
        // Forbidden zone: within 10° of 0, 45, 90, 135, 180, 225, 270, 315
        // We pick from four quadrant-safe ranges then add a random quadrant flip
        double angleDeg;
        do {
            angleDeg = 15 + rng.nextDouble() * 60; // 15°–75° in first quadrant
        } while (Math.abs(angleDeg - 45) < 8);     // avoid ±8° around 45°

        // Randomly assign to one of 4 quadrants
        int quadrant = rng.nextInt(4);
        double angleRad = Math.toRadians(angleDeg);
        dx = SPEED * Math.cos(angleRad);
        dy = SPEED * Math.sin(angleRad);
        if (quadrant == 1 || quadrant == 3) dx = -dx;
        if (quadrant == 2 || quadrant == 3) dy = -dy;

        log.info("Starting velocity: dx={}, dy={} (angle={} deg, quadrant={})",
                 String.format("%.3f", dx), String.format("%.3f", dy), String.format("%.1f", angleDeg), quadrant);
    }

    public void stop() {
        if (tickTask != null) tickTask.cancel(false);
        scheduler.shutdownNow();
        persistState();
    }

    private void persistState() {
        db.saveState(new SimState(
                totalBounces.get(), cornerHits.get(),
                hitsTop.get(), hitsBottom.get(), hitsLeft.get(), hitsRight.get()
        ));
    }

    private void tick() {
        double sm = speedMultiplier;
        x += dx * sm;
        y += dy * sm;

        boolean bounced = false;
        boolean hitTop = false, hitBottom = false, hitLeft = false, hitRight = false;

        // Right wall
        if (x + LOGO_W >= CANVAS_W) {
            x = CANVAS_W - LOGO_W;
            dx = -Math.abs(dx);
            hitRight = true; bounced = true;
        }
        // Left wall
        if (x <= 0) {
            x = 0;
            dx = Math.abs(dx);
            hitLeft = true; bounced = true;
        }
        // Bottom wall
        if (y + LOGO_H >= CANVAS_H) {
            y = CANVAS_H - LOGO_H;
            dy = -Math.abs(dy);
            hitBottom = true; bounced = true;
        }
        // Top wall
        if (y <= 0) {
            y = 0;
            dy = Math.abs(dy);
            hitTop = true; bounced = true;
        }

        if (bounced) {
            totalBounces.incrementAndGet();
            if (hitTop)    hitsTop.incrementAndGet();
            if (hitBottom) hitsBottom.incrementAndGet();
            if (hitLeft)   hitsLeft.incrementAndGet();
            if (hitRight)  hitsRight.incrementAndGet();

            // Corner hit: hitting two walls simultaneously
            boolean isCorner = (hitTop || hitBottom) && (hitLeft || hitRight);
            if (isCorner) {
                cornerHits.incrementAndGet();
                log.info("CORNER HIT! Total corners: {}", cornerHits.get());
                db.recordCornerHit(Instant.now());
            }

            // Record timestamp for bounce rate calc
            bounceTimestamps[bounceHead % bounceTimestamps.length] = System.currentTimeMillis();
            bounceHead++;

            // Persist to DB every 50 bounces
            if (totalBounces.get() % 50 == 0) persistState();
        }

        // Publish snapshot
        snapshot.set(new SimSnapshot(
                (int) Math.round(x), (int) Math.round(y),
                dx, dy,
                totalBounces.get(), cornerHits.get(),
                hitsTop.get(), hitsBottom.get(), hitsLeft.get(), hitsRight.get(),
                computeBounceRate(),
                System.currentTimeMillis() - startTime.toEpochMilli(),
                speedMultiplier
        ));
    }

    /** Bounces in the last 10 seconds. */
    private double computeBounceRate() {
        long now = System.currentTimeMillis();
        long cutoff = now - 10_000L;
        int count = 0;
        for (long ts : bounceTimestamps) {
            if (ts > cutoff) count++;
        }
        return count / 10.0; // per second
    }

    // --- Public read API (non-blocking) ---

    public SimSnapshot getSnapshot() { return snapshot.get(); }

    public long getTotalBounces()  { return totalBounces.get(); }
    public long getCornerHits()    { return cornerHits.get(); }
    public long getHitsTop()       { return hitsTop.get(); }
    public long getHitsBottom()    { return hitsBottom.get(); }
    public long getHitsLeft()      { return hitsLeft.get(); }
    public long getHitsRight()     { return hitsRight.get(); }
    public double getBounceRate()  { return getSnapshot().bounceRate; }
    public double getVelocityX()   { return dx; }
    public double getVelocityY()   { return dy; }
    public long getUptimeMs()      { return startTime == null ? 0 : System.currentTimeMillis() - startTime.toEpochMilli(); }
    /**
     * Set the speed multiplier. Clamped to [SPEED_MIN, SPEED_MAX].
     * Takes effect on the very next tick (volatile read).
     */
    public void setSpeedMultiplier(double multiplier) {
        this.speedMultiplier = Math.max(SPEED_MIN, Math.min(SPEED_MAX, multiplier));
        log.info("Speed multiplier set to {}", String.format("%.2f", this.speedMultiplier));
    }

    public double getSpeedMultiplier() { return speedMultiplier; }

    public double getCornerHitRatio() {
        long total = totalBounces.get();
        return total == 0 ? 0.0 : (double) cornerHits.get() / total * 100.0;
    }
}
