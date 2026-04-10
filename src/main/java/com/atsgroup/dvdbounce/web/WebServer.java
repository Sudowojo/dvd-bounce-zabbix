package com.atsgroup.dvdbounce.web;

import com.atsgroup.dvdbounce.sim.BounceSimulator;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.servlet.DefaultServlet;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Embedded Jetty instance serving the demo UI and JSON API. */
public class WebServer {

    private static final Logger log = LoggerFactory.getLogger(WebServer.class);

    private final Server server;

    public WebServer(int port, BounceSimulator sim) {
        server = new Server(port);

        ServletContextHandler ctx = new ServletContextHandler(ServletContextHandler.NO_SESSIONS);
        ctx.setContextPath("/");

        // JSON state API: GET /api/state
        ctx.addServlet(new ServletHolder(new StateApiServlet(sim)), "/api/state");

        // Speed control API: POST /api/speed
        ctx.addServlet(new ServletHolder(new SpeedApiServlet(sim)), "/api/speed");

        // Static UI (index.html baked into the JAR via classloader)
        ServletHolder staticHolder = new ServletHolder("static", DefaultServlet.class);
        staticHolder.setInitParameter("resourceBase",
                WebServer.class.getClassLoader().getResource("static").toExternalForm());
        staticHolder.setInitParameter("dirAllowed", "false");
        staticHolder.setInitParameter("welcomeServlets", "false");
        staticHolder.setInitParameter("redirectWelcome", "false");
        ctx.addServlet(staticHolder, "/");

        server.setHandler(ctx);
    }

    public void start() throws Exception {
        server.start();
        log.info("Jetty started.");
    }

    public void stop() throws Exception {
        server.stop();
    }
}
