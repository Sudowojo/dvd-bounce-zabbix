package com.atsgroup.dvdbounce.jmx;

/**
 * JMX MBean interface for the DVD Bounce simulation metrics.
 * All attributes are collected by Zabbix Java Gateway.
 */
public interface DvdBounceMXBean {

    // --- Simulation counters ---
    long getTotalBounces();
    long getCornerHits();
    long getHitsTop();
    long getHitsBottom();
    long getHitsLeft();
    long getHitsRight();

    // --- Derived metrics ---
    /** Bounces per second over a rolling 10-second window. */
    double getBounceRate();

    /** Corner hits as a percentage of total bounces. */
    double getCornerHitRatio();

    // --- Current state ---
    double getVelocityX();
    double getVelocityY();
    int    getLogoX();
    int    getLogoY();

    // --- Uptime ---
    /** Simulation uptime in milliseconds since last start. */
    long getSimulationUptimeMs();
}
