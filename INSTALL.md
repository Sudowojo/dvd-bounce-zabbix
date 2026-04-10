# DVD Bounce Demo — Install & Test Guide

## What This App Does

A Java app that runs on your RHEL 9.7 host and:
- Simulates a DVD logo bouncing around a virtual canvas (800×600)
- Counts total bounces, per-wall hits, and corner hits (both walls at once)
- Exposes all metrics via **JMX** for Zabbix Java Gateway collection
- Serves a **live web UI** on port 8080 you can show during demos
- Persists counters to **MariaDB** so stats survive restarts

---

## Prerequisites

```bash
# Java 17 (if not installed)
sudo dnf install java-17-openjdk-devel

# Maven (needed to build — can remove after)
sudo dnf install maven

# Verify
java -version    # should show 17.x
mvn -version
```

---

## Step 1 — Build the JAR

On any machine with Java 17 + Maven and internet access to Maven Central:

```bash
cd dvd-bounce/
chmod +x build.sh
./build.sh
```

This produces `target/dvd-bounce-1.0.0.jar` (~20 MB fat JAR with all dependencies).

---

## Step 2 — Install on the RHEL Host

```bash
# Create app directory and dedicated user
sudo useradd -r -s /sbin/nologin dvdbounce
sudo mkdir -p /opt/dvd-bounce
sudo mkdir -p /var/log/dvd-bounce
sudo chown dvdbounce:dvdbounce /opt/dvd-bounce /var/log/dvd-bounce

# Copy the JAR
sudo cp target/dvd-bounce-1.0.0.jar /opt/dvd-bounce/
sudo chown dvdbounce:dvdbounce /opt/dvd-bounce/dvd-bounce-1.0.0.jar
```

---

## Step 3 — Set Up MariaDB

```bash
sudo dnf install mariadb-server
sudo systemctl enable --now mariadb
sudo mysql_secure_installation   # set root password when prompted

# Create the database and user
sudo mysql -u root -p << 'SQL'
CREATE DATABASE IF NOT EXISTS dvdbounce CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS 'dvdbounce'@'localhost' IDENTIFIED BY 'dvdbounce123';
GRANT ALL PRIVILEGES ON dvdbounce.* TO 'dvdbounce'@'localhost';
FLUSH PRIVILEGES;
SQL
```

> The app creates its own tables (`dvdb_state`, `dvdb_corner_hits`) on first start.

---

## Step 4 — Open Firewall Ports

```bash
# Web UI
sudo firewall-cmd --permanent --add-port=8080/tcp

# JMX (for Zabbix Java Gateway)
sudo firewall-cmd --permanent --add-port=10050/tcp
sudo firewall-cmd --permanent --add-port=10051/tcp   # JMX RMI registry

sudo firewall-cmd --reload
```

---

## Step 5 — Test Run (Foreground First)

Run it manually to confirm everything works before installing as a service:

```bash
sudo -u dvdbounce java \
  -Dcom.sun.management.jmxremote \
  -Dcom.sun.management.jmxremote.port=10050 \
  -Dcom.sun.management.jmxremote.rmi.port=10051 \
  -Dcom.sun.management.jmxremote.authenticate=false \
  -Dcom.sun.management.jmxremote.ssl=false \
  -Djava.rmi.server.hostname=<THIS_HOST_IP> \
  -Dhttp.port=8080 \
  -Ddb.url=jdbc:mariadb://localhost:3306/dvdbounce \
  -Ddb.user=dvdbounce \
  -Ddb.password=dvdbounce123 \
  -jar /opt/dvd-bounce/dvd-bounce-1.0.0.jar
```

Replace `<THIS_HOST_IP>` with the host's actual IP (e.g. `192.168.1.50`).  
This is critical — JMX RMI needs to advertise the right address to Zabbix.

**You should see output like:**
```
22:15:01.234 [main] INFO  c.a.dvdbounce.Main - === DVD Bounce Demo starting ===
22:15:01.235 [main] INFO  c.a.dvdbounce.Main - JVM: OpenJDK 64-Bit Server VM 17.x
22:15:01.410 [main] INFO  c.a.dvdbounce.db.DatabaseManager - Database connected: jdbc:mariadb://localhost:3306/dvdbounce
22:15:01.512 [main] INFO  c.a.dvdbounce.sim.BounceSimulator - BounceSimulator started. Loaded state: totalBounces=0
22:15:01.601 [main] INFO  c.a.dvdbounce.jmx.JmxRegistrar - Registered MBean: com.atsgroup.dvdbounce:type=Simulation,name=DvdBounce
22:15:01.720 [main] INFO  c.a.dvdbounce.Main - Web UI listening on http://0.0.0.0:8080
```

Open a browser to `http://<THIS_HOST_IP>:8080` — you should see the DVD logo bouncing.

**Ctrl+C to stop** (it will persist the counter state to DB on shutdown).

---

## Step 6 — Install the Environment File

Create `/opt/dvd-bounce/dvd-bounce.env` with your config:

```bash
sudo tee /opt/dvd-bounce/dvd-bounce.env << 'EOF'
DVDB_HTTP_PORT=8080
DVDB_JMX_PORT=10050
DVDB_DB_URL=jdbc:mariadb://localhost:3306/dvdbounce
DVDB_DB_USER=dvdbounce
DVDB_DB_PASSWORD=dvdbounce123
DVDB_HOST_IP=192.168.x.x
EOF

# Replace with your actual host IP:
sudo sed -i 's/192.168.x.x/<THIS_HOST_IP>/' /opt/dvd-bounce/dvd-bounce.env
sudo chown dvdbounce:dvdbounce /opt/dvd-bounce/dvd-bounce.env
sudo chmod 640 /opt/dvd-bounce/dvd-bounce.env
```

---

## Step 7 — Install systemd Service

Create `/etc/systemd/system/dvd-bounce.service`:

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
  -Dcom.sun.management.jmxremote.rmi.port=10051 \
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

# Resource limits
LimitNOFILE=65536
TimeoutStopSec=30

[Install]
WantedBy=multi-user.target
EOF
```

Enable and start:

```bash
sudo systemctl daemon-reload
sudo systemctl enable dvd-bounce
sudo systemctl start dvd-bounce
sudo systemctl status dvd-bounce
```

Watch logs:
```bash
sudo journalctl -u dvd-bounce -f
```

---

## Step 8 — Verify JMX with jconsole (Optional)

From any machine with JDK installed:

```bash
jconsole <THIS_HOST_IP>:10050
```

Navigate to **MBeans → com.atsgroup.dvdbounce → Simulation → DvdBounce → Attributes**

You should see all the custom attributes:
- `TotalBounces`, `CornerHits`, `BounceRate`, `CornerHitRatio`
- `HitsTop`, `HitsBottom`, `HitsLeft`, `HitsRight`
- `VelocityX`, `VelocityY`, `LogoX`, `LogoY`
- `SimulationUptimeMs`

Standard JVM MBeans are also available under `java.lang`:
- `Memory` → HeapMemoryUsage
- `Threading` → ThreadCount, PeakThreadCount
- `GarbageCollector` → CollectionCount, CollectionTime
- `OperatingSystem` → ProcessCpuLoad, SystemCpuLoad

---

## Step 9 — Verify the JSON API

```bash
curl -s http://localhost:8080/api/state | python3 -m json.tool
```

Expected output:
```json
{
    "logoX": 342,
    "logoY": 187,
    "velocityX": 3.0,
    "velocityY": 2.5,
    "totalBounces": 47,
    "cornerHits": 0,
    "hitsTop": 11,
    "hitsBottom": 12,
    "hitsLeft": 12,
    "hitsRight": 12,
    "bounceRate": 1.8,
    "cornerHitRatio": 0.0,
    "uptimeMs": 26041,
    "canvasW": 800,
    "canvasH": 600,
    "logoW": 200,
    "logoH": 100
}
```

---

## Troubleshooting

**App starts but web UI is blank / 404:**  
Make sure `static/index.html` is inside the JAR. Run `jar tf dvd-bounce-1.0.0.jar | grep index` — you should see `static/index.html`.

**JMX connection refused from Zabbix:**  
- Confirm port 10050 and 10051 are open: `ss -tlnp | grep 1005`
- Confirm `java.rmi.server.hostname` is set to the host's real IP (not 127.0.0.1)
- Check SELinux: `sudo setsebool -P nis_enabled 1` may be needed

**DB connection failed on startup:**  
The app runs fine without DB — it logs a warning and uses in-memory state only. Check: `sudo mysql -u dvdbounce -p dvdbounce` to verify credentials.

**Corner hits never increment:**  
Corner hits require both a horizontal and vertical wall to be hit on the exact same tick. With the default velocity (dx=3.0, dy=2.5), a corner hit takes about 1600 bounces on average. Let it run — it'll happen. The web UI flashes gold when it does.
