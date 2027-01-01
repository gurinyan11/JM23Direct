#!/system/bin/sh
# stdout is either empty or a single verified attachment basename.
set -eu
base=/storage/emulated/0/JM23_LOG
out=$base/DIRECT_ARCHIVE
cd "$base/DIRECT" || exit 1
mkdir -p "$out"
limit=15728640
hash_file() {
    digest=$(sha256sum "$1") || return 1
    printf '%s' "${digest%% *}"
}
for path in "$out"/JM23Direct_*.tar.gz; do
    [ -f "$path" ] || continue
    [ ! -f "$path.sent" ] || continue
    name=${path##*/}
    printf '%s\n' "$name" | grep -Eq '^JM23Direct_[0-9a-f]{64}\.tar\.gz$' || exit 1
    [ -s "$path.list" ] && [ ! -L "$path" ] && [ "$(wc -c < "$path")" -le "$limit" ] || exit 1
    sum=$(hash_file "$path")
    [ "$name" = "JM23Direct_$sum.tar.gz" ] || { echo "SHA256 mismatch" >&2; exit 1; }
    printf '%s' "$name"
    exit 0
done

now=$(date +%s)
today=$(date +%Y%m%d)
if [ -f "$out/last" ] && [ ! -f "$out/more" ]; then
    last=$(cat "$out/last")
    case "$last" in ''|*[!0-9]*) exit 1;; esac
    [ "$now" -ge "$((last+604800))" ] || exit 0
fi
tmp=$(mktemp -d "$out/work.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
: > "$tmp/sent"
for receipt in "$out"/JM23Direct_*.tar.gz.sent; do
    [ -f "$receipt" ] || continue
    cat "$receipt" >> "$tmp/sent"
done
: > "$tmp/list"
for f in JM23_*_SESSION.csv JM23_*_RECOVERED.csv; do
    [ -s "$f" ] && [ ! -L "$f" ] || continue
    case "$f" in *[!a-zA-Z0-9_.]*) continue;; esac
    printf '%s\n' "$f" | grep -Eq '^JM23_[0-9]{8}_[0-9]{6}_[0-9]{3}(_[0-9]+)?_(SESSION|RECOVERED)\.csv$' || continue
    stamp=${f#JM23_}
    [ "${stamp%%_*}" -lt "$today" ] || continue
    if [ -f "$out/$f.oversize" ]; then
        printf 'Over attachment limit: %s\n' "$f" >&2
        continue
    fi
    if grep -Fxq "$f" "$tmp/sent"; then continue; else [ "$?" = 1 ] || exit 1; fi
    printf '%s\n' "$f" >> "$tmp/list"
done
total=$(wc -l < "$tmp/list")
if [ "$total" -eq 0 ]; then
    rm -f "$out/more"
    exit 0
fi
n=$total
[ "$n" -le 128 ] || n=128
while :; do
    head -n "$n" "$tmp/list" > "$tmp/batch"
    set --
    while IFS= read -r item; do set -- "$@" "$item"; done < "$tmp/batch"
    [ "$#" -eq "$n" ] || exit 1
    tar -cf "$tmp/raw" "$@"
    gzip -c "$tmp/raw" > "$tmp/pack"
    if [ "$(wc -c < "$tmp/pack")" -le "$limit" ]; then break; fi
    if [ "$n" -eq 1 ]; then
        echo "Over attachment limit: $1" >&2
        touch "$out/$1.oversize"
        tail -n +2 "$tmp/list" > "$tmp/rest"
        mv "$tmp/rest" "$tmp/list"
        total=$((total-1))
        [ "$total" -gt 0 ] || exit 0
        n=$total
        [ "$n" -le 128 ] || n=128
        continue
    fi
    n=$((n/2))
done
gzip -dc "$tmp/pack" > "$tmp/check"
cmp "$tmp/raw" "$tmp/check" >/dev/null
sum=$(hash_file "$tmp/pack")
name="JM23Direct_$sum.tar.gz"
[ ! -e "$out/$name" ] && [ ! -e "$out/$name.sent" ] || exit 1
if [ "$total" -gt "$n" ]; then touch "$out/more"; else rm -f "$out/more"; fi
mv "$tmp/batch" "$out/$name.list"
mv "$tmp/pack" "$out/$name"
printf '%s' "$name"
