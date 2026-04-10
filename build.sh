#!/usr/bin/env bash
# =============================================================================
# build.sh — DVD Bounce Demo build script
# Run this on your RHEL 9.7 build host (or any host with Java 17 + Maven).
# Produces: target/dvd-bounce-1.0.0.jar
# =============================================================================
set -euo pipefail

echo "=== DVD Bounce — Build Script ==="
echo ""

# --- Check Java ---
if ! command -v java &>/dev/null; then
  echo "ERROR: java not found. Install with: sudo dnf install java-17-openjdk-devel"
  exit 1
fi
JAVA_VER=$(java -version 2>&1 | awk -F '"' '/version/ {print $2}' | cut -d. -f1)
if [[ "$JAVA_VER" -lt 17 ]]; then
  echo "ERROR: Java 17+ required (found Java $JAVA_VER)"
  exit 1
fi
echo "✓ Java: $(java -version 2>&1 | head -1)"

# --- Check Maven ---
if ! command -v mvn &>/dev/null; then
  echo "ERROR: mvn not found. Install with: sudo dnf install maven"
  exit 1
fi
echo "✓ Maven: $(mvn -version 2>&1 | head -1)"
echo ""

# --- Build ---
echo "Building fat JAR..."
mvn clean package -DskipTests -q

JAR="target/dvd-bounce-1.0.0.jar"
if [[ ! -f "$JAR" ]]; then
  echo "ERROR: Build failed — $JAR not found"
  exit 1
fi

SIZE=$(du -sh "$JAR" | cut -f1)
echo ""
echo "✓ Build successful!"
echo "  JAR: $JAR ($SIZE)"
echo ""
echo "Next step: copy to your target host and follow INSTALL.md"
echo "  scp $JAR user@your-rhel-host:/opt/dvd-bounce/"
