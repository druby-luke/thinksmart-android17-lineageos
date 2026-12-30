#!/system/bin/sh
# Made to run in recovery, before an update writes anything. The private firmware is not in the update: it must
# be on the resource partition already, or the device comes up without graphics, sound and Wi-Fi. Reads only.
# tools/add-firmware.sh put the files there with their checksums (SHA256SUMS), after it had checked which release they are
# of. Devices have different releases, so the update only asks: is every file there, and is it still the same?
# Usage: check-firmware.sh <firmware-files.txt> [folder with the files, instead of the partition]
list=$1
dir=$2
mnt=
if [ -z "$dir" ]; then
    mnt=/tmp/tsv_firmware
    mkdir -p $mnt
    mount -t ext4 -o ro,noload,nodev,nosuid,noexec /dev/block/by-name/resource $mnt || exit 2
    dir=$mnt/tsv
fi
# "|checksum name|checksum name|"
want="|"
if [ -s "$dir/SHA256SUMS" ]; then
    while read -r sum name; do want="$want$sum $name|"; done < "$dir/SHA256SUMS"
else
    echo "no firmware list on this device"
fi
bad=0
total=0
while read -r name; do
    total=$((total + 1))
    have=$(sha256sum "$dir/$name" 2>/dev/null)
    case "$want" in
        *"|${have%% *} $name|"*) [ -n "$have" ] && [ -s "$dir/$name" ] && continue ;;
    esac
    echo "firmware missing or different: $name"
    bad=$((bad + 1))
done < "$list"
[ -z "$mnt" ] || umount $mnt
echo "firmware: $total checked, $bad bad"
[ $total -gt 0 ] && [ $bad = 0 ]
