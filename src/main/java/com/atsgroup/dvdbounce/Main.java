package com.atsgroup.dvdbounce;

import com.atsgroup.dvdbounce.db.DatabaseManager;
import com.atsgroup.dvdbounce.jmx.JmxRegistrar;
import com.atsgroup.dvdbounce.sim.BounceSimulator;
import com.atsgroup.dvdbounce.web.WebServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;

/**
 * DVD Bounce Demo — ATS Group Zabbix Java Gateway demo application.
 *
 * Launch flags (all optional, override via system properties or env vars):
 *   -Dhttp.port=8080          Web UI port (default 8080)
 *   -Djmx.port=10050          JMX RMI port (default 10050)
 *   -Ddb.url=jdbc:mariadb://  MariaDB JDBC URL
 *   -Ddb.user=dvdbounce        DB username
 *   -Ddb.password=secret       DB password
 *
 * The app also reads environment variables:
 *   DVDB_HTTP_PORT, DVDB_JMX_PORT, DVDB_DB_URL, DVDB_DB_USER, DVDB_DB_PASSWORD
 */
public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) throws Exception {
        log.info("=== DVD Bounce Demo starting ===");
        log.info("JVM: {} {}", System.getProperty("java.vm.name"), System.getProperty("java.vm.version"));
        log.info("PID: {}", ProcessHandle.current().pid());

        // --- Config resolution (sys-prop > env > default) ---
        int httpPort = intConfig("http.port", "DVDB_HTTP_PORT", 8080);
        // Read the actual JMX port from the standard jmxremote property (set via
        // -Dcom.sun.management.jmxremote.port=XXXX on the command line).
        // This is what the JVM actually listens on — not our own config property.
        String jmxPortStr = System.getProperty("com.sun.management.jmxremote.port", "not configured");
        String jmxRmiPortStr = System.getProperty("com.sun.management.jmxremote.rmi.port", "not configured");

        // --- Database ---
        DatabaseManager db = new DatabaseManager();
        db.init();

        // --- Bounce simulator ---
        BounceSimulator sim = new BounceSimulator(db);
        sim.start();

        // --- JMX MBeans ---
        JmxRegistrar jmx = new JmxRegistrar(sim);
        jmx.register();
        log.info("JMX MBeans registered. RMI registry port={}, data port={}", jmxPortStr, jmxRmiPortStr);

        // --- Web server ---
        WebServer web = new WebServer(httpPort, sim);
        web.start();

        log.info("Web UI listening on http://0.0.0.0:{}", httpPort);
        log.info("Java Gateway should connect to {}:{} (RMI registry)", 
                 System.getProperty("java.rmi.server.hostname", "<hostname not set>"), jmxPortStr);

        // --- Shutdown hook ---
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received, persisting state...");
            try { sim.stop(); } catch (Exception e) { log.warn("Sim stop error", e); }
            try { db.close(); } catch (Exception e) { log.warn("DB close error", e); }
            try { web.stop(); } catch (Exception e) { log.warn("Web stop error", e); }
            log.info("Goodbye.");
        }, "shutdown-hook"));
    }

    /** Resolve int config: sys prop first, then env var, then default. */
    static int intConfig(String sysProp, String envVar, int defaultVal) {
        String val = System.getProperty(sysProp);
        if (val == null) val = System.getenv(envVar);
        if (val == null) return defaultVal;
        try { return Integer.parseInt(val.trim()); }
        catch (NumberFormatException e) { return defaultVal; }
    }

    /** Resolve string config: sys prop first, then env var, then default. */
    public static String strConfig(String sysProp, String envVar, String defaultVal) {
        String val = System.getProperty(sysProp);
        if (val == null) val = System.getenv(envVar);
        return (val != null && !val.isBlank()) ? val.trim() : defaultVal;
    }
}
