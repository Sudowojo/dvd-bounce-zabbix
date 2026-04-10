# DVD Bounce Demo — Zabbix JMX Demo App

A Java application that runs on RHEL 9.7, simulates a bouncing DVD logo, and exposes rich metrics via JMX for collection by the Zabbix Java Gateway. Built by ATS Group as a live demo for Galileo Suite monitoring capabilities.

Transparency: built with Claude - for internal lab/test purposes - do not use in production.

---

## What It Does

- Simulates a DVD logo bouncing around an 800×600 virtual canvas at 30fps
- Counts total wall hits, per-wall hits, and **corner hits** (both walls simultaneously — the rare event from *The Office*)
- Exposes all simulation metrics as **custom JMX MBeans** alongside standard JVM metrics
- Serves a **live web UI** on port 8080 styled with the Galileo Suite design system
- Persists bounce counters to **MariaDB** so stats survive service restarts
- Ships with a **Zabbix 7.0 template** (`template_java_dvd_bounce.yaml`) covering custom MBeans, JVM memory, GC, threading, and class loading

---

## Architecture

```
Browser
  └── http://<host>:8080          Web UI (Jetty, embedded)
        ├── GET  /api/state       JSON snapshot of sim state (polled at 10 Hz)
        └── POST /api/speed       Adjust bounce speed live { "multiplier": 2.5 }

Zabbix Proxy
  └── Java Gateway ──→ <host>:12345   JMX RMI registry
                   ──→ <host>:12346   JMX RMI data port
                         └── com.atsgroup.dvdbounce:type=Simulation,name=DvdBounce
                         └── java.lang:type=Memory / Threading / Runtime / ...

MariaDB
  └── dvdbounce database
        ├── dvdb_state        (persisted counters)
        └── dvdb_corner_hits  (corner hit audit log with timestamps)
```

---

## Project Structure

```
dvd-bounce/
├── pom.xml                          Maven build (fat JAR via maven-shade-plugin)
├── build.sh                         One-shot build script
├── INSTALL.md                       Full installation walkthrough
├── zabbix/
│   └── template_java_dvd_bounce.yaml  Zabbix 7.0 template
└── src/main/java/com/atsgroup/dvdbounce/
    ├── Main.java                    Entry point, wires everything together
    ├── sim/
    │   ├── BounceSimulator.java     Physics engine + metrics (30fps scheduler)
    │   ├── SimSnapshot.java         Immutable snapshot for lock-free reads
    │   └── SimState.java            DB transfer object
    ├── jmx/
    │   ├── DvdBounceMXBean.java     MBean interface
    │   ├── DvdBounceBean.java       MBean implementation
    │   └── JmxRegistrar.java        Registers MBeans in the platform MBeanServer
    ├── web/
    │   ├── WebServer.java           Embedded Jetty setup
    │   ├── StateApiServlet.java     GET /api/state
    │   └── SpeedApiServlet.java     POST /api/speed
    └── db/
        └── DatabaseManager.java     HikariCP + MariaDB persistence
```

---

## Prerequisites

| Requirement | Version |
|---|---|
| Java | 17+ |
| Maven | 3.6+ (build machine only) |
| MariaDB | 10.x+ |
| RHEL | 9.x |
| Zabbix | 7.0 (for template import) |
| Zabbix Java Gateway | Any version compatible with Zabbix 7.0 |

---

## Building

On any machine with Java 17, Maven, and access to Maven Central:

```bash
git clone https://github.com/Sudowojo/dvd-bounce.git
cd dvd-bounce/
chmod +x build.sh
./build.sh
```

Produces `target/dvd-bounce-1.0.0.jar` (~20 MB fat JAR, all dependencies included).

---

## Installation on RHEL 9.7

See [INSTALL.md](INSTALL.md) for the full step-by-step guide. Summary:

### 1. Create user and directories

```bash
sudo useradd -r -s /sbin/nologin dvdbounce
sudo mkdir -p /opt/dvd-bounce /var/log/dvd-bounce
sudo chown dvdbounce:dvdbounce /opt/dvd-bounce /var/log/dvd-bounce
sudo cp target/dvd-bounce-1.0.0.jar /opt/dvd-bounce/
```

### 2. Set up MariaDB

```bash
sudo dnf install mariadb-server
sudo systemctl enable --now mariadb
sudo mysql -u root -p << 'SQL'
CREATE DATABASE IF NOT EXISTS dvdbounce CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'dvdbounce'@'localhost' IDENTIFIED BY 'dvdbounce123';
GRANT ALL PRIVILEGES ON dvdbounce.* TO 'dvdbounce'@'localhost';
FLUSH PRIVILEGES;
SQL
```

The app creates its own tables (`dvdb_state`, `dvdb_corner_hits`) on first start.

### 3. Create the environment file

```bash
sudo tee /opt/dvd-bounce/dvd-bounce.env << 'EOF'
DVDB_HTTP_PORT=8080
DVDB_JMX_PORT=12345
DVDB_DB_URL=jdbc:mariadb://localhost:3306/dvdbounce
DVDB_DB_USER=dvdbounce
DVDB_DB_PASSWORD=dvdbounce123
DVDB_HOST_IP=192.168.x.x
EOF
sudo chown dvdbounce:dvdbounce /opt/dvd-bounce/dvd-bounce.env
sudo chmod 640 /opt/dvd-bounce/dvd-bounce.env
```

> **Important:** Set `DVDB_HOST_IP` to the host's actual network IP. This is what the Zabbix Java Gateway will connect to. It must be reachable from the proxy server.

### 4. Install the systemd service

```bash
sudo tee /etc/systemd/system/dvd-bounce.service << 'EOF'
[Unit]
Description=DVD Bounce Demo — Zabbix JMX Demo App
After=network.target mariadb.service
Wants=mariadb.service

[Service]
Type=simple
User=dvdbounce
Group=dvdbounce
WorkingDirectory=/opt/dvd-bounce
EnvironmentFile=/opt/dvd-bounce/dvd-bounce.env

ExecStart=/usr/bin/java \
  -Xms64m -Xmx256m \
  -Dcom.sun.management.jmxremote \
  -Dcom.sun.management.jmxremote.port=${DVDB_JMX_PORT} \
  -Dcom.sun.management.jmxremote.rmi.port=12346 \
  -Dcom.sun.management.jmxremote.authenticate=false \
  -Dcom.sun.management.jmxremote.ssl=false \
  -Djava.rmi.server.hostname=${DVDB_HOST_IP} \
  -Dhttp.port=${DVDB_HTTP_PORT} \
  -Ddb.url=${DVDB_DB_URL} \
  -Ddb.user=${DVDB_DB_USER} \
  -Ddb.password=${DVDB_DB_PASSWORD} \
  -jar /opt/dvd-bounce/dvd-bounce-1.0.0.jar

Restart=on-failure
RestartSec=10
StandardOutput=journal
StandardError=journal
SyslogIdentifier=dvd-bounce
LimitNOFILE=65536
TimeoutStopSec=30

[Install]
WantedBy=multi-user.target
EOF

sudo systemctl daemon-reload
sudo systemctl enable --now dvd-bounce
sudo systemctl status dvd-bounce
```

### 5. Open firewall ports

```bash
sudo firewall-cmd --permanent --add-port=8080/tcp   # Web UI
sudo firewall-cmd --permanent --add-port=12345/tcp  # JMX RMI registry
sudo firewall-cmd --permanent --add-port=12346/tcp  # JMX RMI data
sudo firewall-cmd --reload
```

---

## Verify It's Running

```bash
# Check service status
sudo systemctl status dvd-bounce

# Watch logs
sudo journalctl -u dvd-bounce -f

# Hit the JSON API
curl -s http://localhost:8080/api/state | python3 -m json.tool

# Open the web UI
http://<host-ip>:8080
```

Expected log output on a healthy start:

```
INFO  com.atsgroup.dvdbounce.Main - === DVD Bounce Demo starting ===
INFO  com.atsgroup.dvdbounce.Main - JVM: OpenJDK 64-Bit Server VM 17.x
INFO  com.zaxxer.hikari.HikariDataSource - dvdb-pool - Start completed.
INFO  c.a.dvdbounce.db.DatabaseManager - Database connected: jdbc:mariadb://localhost:3306/dvdbounce
INFO  c.a.dvdbounce.sim.BounceSimulator - BounceSimulator started. Loaded state: totalBounces=0
INFO  c.a.dvdbounce.jmx.JmxRegistrar - Registered MBean: com.atsgroup.dvdbounce:type=Simulation,name=DvdBounce
INFO  c.a.dvdbounce.Main - JMX MBeans registered. RMI registry port=12345, data port=12346
INFO  c.a.dvdbounce.Main - Web UI listening on http://0.0.0.0:8080
```

---

## JMX Metrics

### Custom Simulation MBeans

Object name: `com.atsgroup.dvdbounce:type=Simulation,name=DvdBounce`

| Attribute | Type | Description |
|---|---|---|
| `TotalBounces` | long | All wall hits since first run (persisted) |
| `CornerHits` | long | Times the logo hit two walls simultaneously |
| `HitsTop` | long | Top wall hit count |
| `HitsBottom` | long | Bottom wall hit count |
| `HitsLeft` | long | Left wall hit count |
| `HitsRight` | long | Right wall hit count |
| `BounceRate` | double | Bounces per second (10s rolling window) |
| `CornerHitRatio` | double | Corner hits as % of total bounces |
| `VelocityX` | double | Current horizontal velocity (px/tick) |
| `VelocityY` | double | Current vertical velocity (px/tick) |
| `LogoX` | int | Current logo X position (0–600 virtual px) |
| `LogoY` | int | Current logo Y position (0–500 virtual px) |
| `SimulationUptimeMs` | long | Ms since last service start |

### Standard JVM MBeans (also collected)

`java.lang:type=Memory` — heap/non-heap used, committed, max  
`java.lang:type=Threading` — thread count, daemon threads, peak  
`java.lang:type=Runtime` — JVM uptime, name, version  
`java.lang:type=OperatingSystem` — process CPU load, file descriptors  
`java.lang:type=ClassLoading` — loaded/unloaded class counts  
`java.lang:type=Compilation` — JIT compiler name and time  
`java.lang:name=*,type=GarbageCollector` — GC collections/sec (discovered)  
`java.lang:name=*,type=MemoryPool` — per-pool usage (discovered)  

---

## REST API

### GET /api/state

Returns the current simulation state as JSON. Polled by the UI at 10 Hz.

```json
{
  "logoX": 342,
  "logoY": 187,
  "velocityX": 3.12,
  "velocityY": -2.67,
  "totalBounces": 1842,
  "cornerHits": 1,
  "hitsTop": 445,
  "hitsBottom": 461,
  "hitsLeft": 470,
  "hitsRight": 466,
  "bounceRate": 1.80,
  "cornerHitRatio": 0.05,
  "uptimeMs": 1024133,
  "speedMultiplier": 1.0,
  "speedMin": 0.25,
  "speedMax": 10.0,
  "canvasW": 800,
  "canvasH": 600,
  "logoW": 200,
  "logoH": 100
}
```

### POST /api/speed

Adjusts the simulation speed multiplier in real time. No restart required.

```bash
curl -s -X POST http://localhost:8080/api/speed \
  -H "Content-Type: application/json" \
  -d '{"multiplier": 3.0}'
```

Valid range: `0.25` (quarter speed) to `10.0` (10x speed).

---

## Web UI

Open `http://<host-ip>:8080` in a browser.

- **Simulation canvas** — live DVD logo bouncing, color changes on every wall hit, gold flash on corner hits
- **Metrics row** — total bounces, corner hits (with %), bounce rate, session uptime
- **Speed slider** — drag to adjust speed from 0.25x to 10x in real time
- **Wall hits row** — per-wall breakdown (top, bottom, left, right)

The UI polls `/api/state` every 100ms and updates all values without page refresh.

---

## Zabbix Setup

### Import the template

Configuration → Templates → Import → select `zabbix/template_java_dvd_bounce.yaml`

### Configure the host

On the host running this app, add a **JMX interface**:

- Configuration → Hosts → (your host) → Interfaces → Add → JMX
- IP: the host's network IP
- Port: `12345`

Then link the template: Templates tab → Link new template → **Java DVD Bounce by ATS**

Since the app runs with `authenticate=false`, leave `{$JMX.USER}` and `{$JMX.PASSWORD}` blank.

### Zabbix Proxy / Java Gateway

On your proxy server, ensure `/etc/zabbix/zabbix_proxy.conf` has:

```
JavaGateway=127.0.0.1
JavaGatewayPort=10052
StartJavaPollers=5
```

```bash
sudo systemctl restart zabbix-proxy
sudo systemctl status zabbix-java-gateway
```

### Force discovery rules to run immediately

Configuration → Hosts → (your host) → Discovery rules → click **Execute now** on:
- `Garbage collector discovery`
- `Memory pool discovery`

### Dashboard

The template includes a pre-built dashboard **"DVD Bounce: Overview"** with four pages:
- **Simulation** — bounce counters graph, bounce rate graph, big-number widgets
- **JVM** — threading, class loading, file descriptors
- **Memory Pools** — discovered pool graphs
- **Garbage Collectors** — discovered GC collection rate graphs

---

## Physics Notes

The bounce trajectory uses a randomized starting angle on each service start, chosen to avoid degenerate periodic paths. Specifically:

- Angle is picked from 15°–75° (first quadrant), excluding ±8° around 45° (pure diagonal)
- A random quadrant flip is applied so the logo doesn't always start heading the same direction
- Because `Math.cos` / `Math.sin` produce irrational values relative to the integer canvas dimensions, the trajectory never exactly repeats

**Corner hits** require both a horizontal and vertical wall to be detected on the exact same 33ms tick. With default speed this happens roughly once every 1,000–2,000 bounces depending on the starting angle. The Zabbix template fires an INFO trigger every time one occurs.

---

## Troubleshooting

**Port conflict on startup**  
Port 10050 is the Zabbix agent — use 12345/12346 for JMX (already the default in this setup).

**JMX items show "not supported" in Zabbix**  
- Confirm ports 12345 and 12346 are open: `ss -tlnp | grep 1234`
- Confirm `java.rmi.server.hostname` is the host's real network IP, not 127.0.0.1
- SELinux may need: `sudo setsebool -P nis_enabled 1`

**Web UI shows stale data or status dot turns red**  
The `/api/state` fetch failed. Check the service is running and port 8080 is reachable.

**App starts but DB connection fails**  
The app runs in memory-only mode and logs a warning. Counters won't survive restarts. Verify: `sudo mysql -u dvdbounce -pdvdbounce123 dvdbounce`

**Corner hits counter is zero after a long time**  
They're rare by design — typically 1 per 1,000–2,000 bounces. Crank the speed slider up to accelerate things during a demo.

---

## License

MIT — see [LICENSE](LICENSE)

---

*Built with Java 17, Jetty 11, HikariCP, MariaDB Connector/J, Jackson, Logback.*  
*Zabbix template compatible with Zabbix 7.0.*

