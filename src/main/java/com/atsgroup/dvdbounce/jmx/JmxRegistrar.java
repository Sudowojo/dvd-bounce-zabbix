package com.atsgroup.dvdbounce.jmx;

import com.atsgroup.dvdbounce.sim.BounceSimulator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.management.*;
import java.lang.management.ManagementFactory;

/**
 * Registers all custom MBeans into the platform MBeanServer.
 *
 * Zabbix Java Gateway collects these via JMX using object name patterns like:
 *   com.atsgroup.dvdbounce:type=Simulation,name=DvdBounce
 */
public class JmxRegistrar {

    private static final Logger log = LoggerFactory.getLogger(JmxRegistrar.class);

    public static final String DOMAIN      = "com.atsgroup.dvdbounce";
    public static final String OBJECT_NAME = DOMAIN + ":type=Simulation,name=DvdBounce";

    private final BounceSimulator sim;

    public JmxRegistrar(BounceSimulator sim) {
        this.sim = sim;
    }

    public void register() throws Exception {
        MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName(OBJECT_NAME);

        DvdBounceBean bean = new DvdBounceBean(sim);
        if (mbs.isRegistered(name)) {
            mbs.unregisterMBean(name);
        }
        mbs.registerMBean(bean, name);
        log.info("Registered MBean: {}", OBJECT_NAME);

        // Log all standard JVM MBean domains too (informational)
        log.debug("Available MBean domains: {}", String.join(", ", mbs.getDomains()));
    }
}
