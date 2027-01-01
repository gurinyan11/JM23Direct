#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
src=app/src/main/java/jp/jm23/direct
panel=app/src/main/java/jp/jm23/panel
javac -encoding UTF-8 -d "$dir" \
    "$src/Ecu.java" "$src/Reception.java" "$src/Protocol.java" "$src/TrialLog.java" \
    "$src/WitAngles.java" "$src/TpmsFrameParser.java" "$src/TpmsValueDecoder.java" \
    "$src/Tires.java" "$src/SensorProfile.java" "$src/UsbHistory.java" \
    "$panel/Caption.java" "$panel/Pose.java" "$panel/Truck.java" "$panel/Instruments.java" \
    "$src/AccGate.java" "$src/SessionCopy.java" tests/AutoBench.java \
    tests/Bench.java tests/PanelBench.java tests/TiltBench.java tests/SensorBench.java tests/LogBench.java
java -cp "$dir" jp.jm23.direct.Bench
java -cp "$dir" jp.jm23.panel.PanelBench
java -cp "$dir" jp.jm23.direct.TiltBench
java -cp "$dir" jp.jm23.direct.SensorBench "$@"
java -cp "$dir" jp.jm23.direct.LogBench
java -cp "$dir" jp.jm23.direct.AutoBench "$dir"
