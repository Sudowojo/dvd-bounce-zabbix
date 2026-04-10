package com.atsgroup.dvdbounce.sim;

/** Immutable snapshot published every tick. Read by web and JMX without locks. */
public final class SimSnapshot {

    public static final SimSnapshot ZERO = new SimSnapshot(0,0,0,0,0,0,0,0,0,0,0,0,1.0);

    public final int    logoX;
    public final int    logoY;
    public final double velocityX;
    public final double velocityY;
    public final long   totalBounces;
    public final long   cornerHits;
    public final long   hitsTop;
    public final long   hitsBottom;
    public final long   hitsLeft;
    public final long   hitsRight;
    public final double bounceRate;      // per second (10s window)
    public final long   uptimeMs;
    public final double speedMultiplier;

    public SimSnapshot(int logoX, int logoY, double velocityX, double velocityY,
                       long totalBounces, long cornerHits,
                       long hitsTop, long hitsBottom, long hitsLeft, long hitsRight,
                       double bounceRate, long uptimeMs, double speedMultiplier) {
        this.logoX        = logoX;
        this.logoY        = logoY;
        this.velocityX    = velocityX;
        this.velocityY    = velocityY;
        this.totalBounces = totalBounces;
        this.cornerHits   = cornerHits;
        this.hitsTop      = hitsTop;
        this.hitsBottom   = hitsBottom;
        this.hitsLeft     = hitsLeft;
        this.hitsRight    = hitsRight;
        this.bounceRate      = bounceRate;
        this.uptimeMs        = uptimeMs;
        this.speedMultiplier = speedMultiplier;
    }
}
