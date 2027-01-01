#!/system/bin/sh
# MacroDroid invokes this only after SendEmailAction reports success.
set -eu
cd /storage/emulated/0/JM23_LOG/DIRECT_ARCHIVE
name='{lv=Archive}'
printf '%s\n' "$name" | grep -Eq '^JM23Direct_[0-9a-f]{64}\.tar\.gz$' || exit 1
[ -s "$name.list" ] && [ ! -e "$name.sent" ] || exit 1
digest=$(sha256sum "$name")
[ "$name" = "JM23Direct_${digest%% *}.tar.gz" ] || exit 1
tmp=$(mktemp ./success.XXXXXX)
trap 'rm -f "$tmp"' EXIT
date +%s > "$tmp"
mv "$tmp" last
mv "$name.list" "$name.sent"
