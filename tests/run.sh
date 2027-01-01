#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
src=app/src/main/java/jp/jm23/direct
javac -encoding UTF-8 -d "$dir" "$src/Ecu.java" "$src/Reception.java" "$src/Protocol.java" "$src/TrialLog.java" tests/Bench.java
java -cp "$dir" jp.jm23.direct.Bench
panel=app/src/main/java/jp/jm23/panel
javac -encoding UTF-8 -d "$dir" "$panel/Caption.java" "$panel/Pose.java" "$panel/Truck.java" "$panel/Instruments.java" tests/PanelBench.java
java -cp "$dir" jp.jm23.panel.PanelBench
javac -encoding UTF-8 -d "$dir" "$src/WitAngles.java" tests/TiltBench.java
java -cp "$dir" jp.jm23.direct.TiltBench
javac -encoding UTF-8 -cp "$dir" -d "$dir" "$src/TpmsFrameParser.java" "$src/TpmsValueDecoder.java" "$src/Tires.java" "$src/SensorProfile.java" "$src/UsbHistory.java" tests/SensorBench.java
java -cp "$dir" jp.jm23.direct.SensorBench "$@"
