#!/bin/bash
# Adds the private firmware to a copy of the "resource" partition of a device, in its own directory tsv/. The files that
# Lenovo keeps on that partition stay as they are: the partition is never formatted. See docs/flashing.md.
# Needs e2fsprogs. Works on files only; reading and writing the partition is a separate step.
set -euo pipefail
allow_unknown=false
if [[ ${1:-} == --allow-unknown ]]; then allow_unknown=true; shift; fi
[[ $# == 3 ]] || { echo "Usage: $0 [--allow-unknown] RESOURCE.img FIRMWARE_DIR OUTPUT.img" >&2; exit 2; }
input=$(realpath "$1") firmware=$(realpath "$2") output=$3
root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
stop() { echo "STOPPED: $*" >&2; exit 1; }
for tool in debugfs e2fsck; do command -v $tool >/dev/null || stop "$tool not found, install e2fsprogs"; done
[[ ! -e $output ]] || stop "output exists: $output"
[[ $(od -An -tx2 -j1080 -N2 "$input" | tr -d ' ') == ef53 ]] || stop "not an ext4 image: $input"
work=$(mktemp -d "$(dirname -- "$(realpath -m "$output")")/.tsv-resource.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
# Every device has a partition of this size; another image, written to it later, would replace the files of the maker.
[[ $(stat -c %s "$input") == 373293056 ]] || stop "not the size of the resource partition: $input"
mkdir "$work/before" "$work/after"
list=$root/config/firmware-files.txt
while read -r name; do [[ -s $firmware/$name ]] || stop "missing or empty in $firmware: $name"; done < "$list"

# The update cannot tell later whether these files are any good, so look at that here.
release=
for manifest in "$root"/config/firmware-*.sha256; do
    if (cd "$firmware" && sha256sum --status --check "$manifest" 2>/dev/null); then
        release=$(basename -- "$manifest" .sha256); break
    fi
done
if [[ -n $release ]]; then echo "Firmware of a known release: ${release#firmware-}"
elif $allow_unknown; then echo "WARNING: this firmware is not of a known release, nobody has tried it with this system" >&2
else stop "the firmware is not a complete known release; --allow-unknown accepts it"; fi
# As in extract-firmware.sh: never another tuning for the speaker. It is the same in every known release.
speaker=qcom/msm8953/lenovo/cd-18781y/tas5782mRCA1.bin
grep -qxF "$(cd "$firmware" && sha256sum "$speaker")" "$root"/config/firmware-*.sha256 ||
    stop "the speaker tuning is not the calibrated one: $speaker"
(cd "$firmware" && sha256sum --status --check "$root/config/fluence.sha256" 2>/dev/null) || stop "the speech firmware is missing or different (tools/extract-fluence.py)"
(cd "$firmware" && xargs -d '\n' sha256sum < "$list") > "$work/SHA256SUMS" || stop "files are missing in $firmware"

cp --reflink=auto "$input" "$work/image"
# A device that was not shut down cleanly leaves changes in the journal: put those in place first, in the copy.
status=0; e2fsck -fp "$work/image" >/dev/null 2>&1 || status=$?
((status < 2)) || stop "the partition has errors that need a closer look (e2fsck: $status)"
[[ $(debugfs -R "stat /tsv" "$work/image" 2>&1) == *"File not found"* ]] || stop "there is a directory tsv on this partition already"
debugfs -R "rdump / \"$work/before\"" "$work/image" >/dev/null 2>&1
# debugfs also ends well when it could not read a file: every used inode after the ten reserved ones has to be there
used=$(debugfs -R stats "$work/image" 2>/dev/null | awk '/^Inode count:/ { n = $3 } /^Free inodes:/ { print n - $3 - 10 }')
[[ $(find "$work/before" -mindepth 1 | wc -l) == "$used" ]] || stop "not every file on the partition can be read"
attributes_before=$(debugfs -R "ls -l /" "$work/image" 2>/dev/null | awk '$NF != "." && $NF != ".."')

names=$(<"$list")
directories=$({ echo; while read -r name; do
    while [[ $name == */* ]]; do name=${name%/*}; echo "/$name"; done; done <<<"$names"; } | sort -u)
label() { printf '%s\0' "u:object_r:$1:s0" > "$work/$1"; }
label vendor_firmware_file; label vendor_thinksmart_fluence_file
attributes() { # path mode
    local type=vendor_firmware_file
    [[ $1 != /tsv/thinksmart/fluence* ]] || type=vendor_thinksmart_fluence_file
    printf 'sif %s mode %s\nsif %s uid 0\nsif %s gid 0\nea_set -f "%s" %s security.selinux\n' \
        "$1" "$2" "$1" "$1" "$work/$type" "$1"
}
{
    while read -r directory; do echo "mkdir /tsv$directory"; attributes "/tsv$directory" 040755; done <<<"$directories"
    while read -r name; do
        echo "write \"$firmware/$name\" /tsv/$name"; attributes "/tsv/$name" 0100644
    done <<<"$names"
    echo "write \"$work/SHA256SUMS\" /tsv/SHA256SUMS"; attributes /tsv/SHA256SUMS 0100644
} > "$work/commands"
debugfs -w -f "$work/commands" "$work/image" > "$work/log" 2>&1

# debugfs does not report errors with its exit code, so look at the result
e2fsck -fn "$work/image" >/dev/null 2>&1 || stop "the new image has errors"
debugfs -R "rdump / \"$work/after\"" "$work/image" >/dev/null 2>&1
sh "$root/config/check-firmware.sh" "$list" "$work/after/tsv" || stop "the files did not arrive in the image"
while read -r path; do
    [[ $(debugfs -R "ea_get $path security.selinux" "$work/image" 2>/dev/null) == *vendor_*_file:s0* ]] || stop "no label on $path"
done < <(sed 's#^#/tsv/#' <<<"$names")
rm -r "$work/after/tsv"
diff -r "$work/before" "$work/after" >/dev/null || stop "files of the maker changed"
[[ $(debugfs -R "ls -l /" "$work/image" 2>/dev/null | awk '$NF != "." && $NF != ".." && $NF != "tsv"') == "$attributes_before" ]] ||
    stop "owner, mode or date of a file of the maker changed"
[[ $(stat -c %s "$work/image") == $(stat -c %s "$input") ]] || stop "the size changed"
mv -n "$work/image" "$output"
[[ ! -e $work/image ]] || stop "output exists: $output"
echo "OK: $output has the firmware in tsv/; all $(find "$work/before" -type f | wc -l) other files are unchanged"
