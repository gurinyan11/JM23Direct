#!/bin/sh
# Host-side USB lifecycle simulation with temporary Android stand-ins.
set -eu
cd "$(dirname "$0")/.."
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
src=app/src/main/java/jp/jm23/direct
for f in UsbHub Ch340Port UsbPort; do
    sed '/^import android\./d' "$src/$f.java" > "$dir/$f.java"
done
javac -encoding UTF-8 -d "$dir" "$src/Ecu.java" "$src/TrialLog.java" "$src/WitAngles.java" "$src/TpmsFrameParser.java" "$src/TpmsValueDecoder.java" "$src/Tires.java" "$src/SensorProfile.java" "$src/UsbHistory.java" tests/SensorBench.java tests/UsbBench.java "$dir"/*.java
java -ea -cp "$dir" jp.jm23.direct.UsbBench
