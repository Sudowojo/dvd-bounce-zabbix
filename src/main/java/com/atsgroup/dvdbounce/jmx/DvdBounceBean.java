package com.atsgroup.dvdbounce.jmx;

import com.atsgroup.dvdbounce.sim.BounceSimulator;
import com.atsgroup.dvdbounce.sim.SimSnapshot;

/** Implements the DvdBounceMXBean, delegating all reads to BounceSimulator snapshots. */
public class DvdBounceBean implements DvdBounceMXBean {

    private final BounceSimulator sim;

    public DvdBounceBean(BounceSimulator sim) { this.sim = sim; }

    @Override public long   getTotalBounces()        { return sim.getTotalBounces(); }
    @Override public long   getCornerHits()           { return sim.getCornerHits(); }
    @Override public long   getHitsTop()              { return sim.getHitsTop(); }
    @Override public long   getHitsBottom()           { return sim.getHitsBottom(); }
    @Override public long   getHitsLeft()             { return sim.getHitsLeft(); }
    @Override public long   getHitsRight()            { return sim.getHitsRight(); }
    @Override public double getBounceRate()           { return sim.getBounceRate(); }
    @Override public double getCornerHitRatio()       { return sim.getCornerHitRatio(); }
    @Override public double getVelocityX()            { return sim.getSnapshot().velocityX; }
    @Override public double getVelocityY()            { return sim.getSnapshot().velocityY; }
    @Override public int    getLogoX()                { return sim.getSnapshot().logoX; }
    @Override public int    getLogoY()                { return sim.getSnapshot().logoY; }
    @Override public long   getSimulationUptimeMs()  { return sim.getUptimeMs(); }
}
