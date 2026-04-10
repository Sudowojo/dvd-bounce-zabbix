package com.atsgroup.dvdbounce.sim;

/** Plain data holder for DB persistence. */
public class SimState {
    public final long totalBounces;
    public final long cornerHits;
    public final long hitsTop;
    public final long hitsBottom;
    public final long hitsLeft;
    public final long hitsRight;

    public SimState(long totalBounces, long cornerHits,
                    long hitsTop, long hitsBottom, long hitsLeft, long hitsRight) {
        this.totalBounces = totalBounces;
        this.cornerHits   = cornerHits;
        this.hitsTop      = hitsTop;
        this.hitsBottom   = hitsBottom;
        this.hitsLeft     = hitsLeft;
        this.hitsRight    = hitsRight;
    }

    public static SimState zero() {
        return new SimState(0, 0, 0, 0, 0, 0);
    }
}
