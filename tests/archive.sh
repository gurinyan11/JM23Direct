#!/bin/sh
# Simulate triggers and Gmail's result with an isolated shared directory, no network.
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base=$tmp/JM23_LOG
src=$base/DIRECT
dst=$base/DIRECT_ARCHIVE
mkdir -p "$src"
sed "s|/storage/emulated/0|$tmp|g" macrodroid/prep.sh > "$tmp/prep"
prepare() { sh "$tmp/prep"; }
success() {
    sed "s|/storage/emulated/0|$tmp|g;s|{lv=Archive}|$1|g" macrodroid/ack.sh > "$tmp/ack"
    sh "$tmp/ack"
}
early=JM23_20200101_000000_123_SESSION.csv
extra=JM23_20200101_111111_123_1_RECOVERED.csv
printf 'data\r\n' > "$src/$early"
echo "test" > "$src/JM23_$(date +%Y%m%d)_121212_444_SESSION.csv"
echo "test" > "$src/other.csv"
echo "test" > "$src/$early.part"
p=$(prepare)
[ "$p" = "$(prepare)" ] && [ -s "$dst/$p" ] || exit 1
[ "$(tar -tzf "$dst/$p")" = "$early" ]
cp "$dst/$p" "$tmp/copy"
echo 0 >> "$dst/$p"
if prepare 2>/dev/null || success "$p" 2>/dev/null; then exit 1; fi
cp "$tmp/copy" "$dst/$p"
success "$p"
[ -s "$dst/$p.sent" ]
echo "recovered" > "$src/$extra"
[ -z "$(prepare)" ]
echo 1 > "$dst/last"
p=$(prepare)
[ "$(tar -tzf "$dst/$p")" = "$extra" ]
success "$p"
echo 1 > "$dst/last"
sed -i 's/n=128/n=1/;s/-le 128/-le 1/' "$tmp/prep"
for n in 100 101; do
    echo "more" > "$src/JM23_20200102_123456_${n}_SESSION.csv"
done
p=$(prepare)
[ -f "$dst/more" ]
success "$p"
q=$(prepare)
[ "$p" != "$q" ] && [ -n "$q" ] || exit 1
success "$q"
[ ! -f "$dst/more" ] && [ -z "$(prepare)" ] && [ -f "$src/$early" ] || exit 1
echo 'Archive gating, retry, digest, ack, batches and source preservation OK'
echo 1 > "$dst/last"
sed -i 's/limit=15728640/limit=2048/' "$tmp/prep"
big=JM23_20200103_123456_789_SESSION.csv
small=JM23_20200104_123456_789_SESSION.csv
dd if=/dev/urandom of="$src/$big" bs=4096 count=1 2>/dev/null
echo small > "$src/$small"
p=$(prepare)
[ -f "$dst/$big.oversize" ] && [ "$(tar -tzf "$dst/$p")" = "$small" ] || exit 1
echo "Oversize isolation OK"
