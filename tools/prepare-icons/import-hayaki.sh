#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Regenerate Android assets with ImageMagick 7 from the Hayaki-iOS artwork: the revision pinned in
# docs/brand/themes.json, or with --worktree the checkout as it stands, for artwork not committed yet.
set -euo pipefail
ios=${1:?Pass a checkout of amemiya02/Hayaki-iOS}
from=${2:-pinned}
root=$(git rev-parse --show-toplevel)
revision=$(python3 -c 'import json, sys; print(json.load(sys.stdin)["revision"])' < "$root/docs/brand/themes.json")
res="$root/AnkiDroid/src/main/res"
ground=$(sed -n 's/.*name="hayaki_icon_background">\(#[0-9A-Fa-f]*\)<.*/\1/p' "$res/values/hayaki_brand.xml")
: "${ground:?No hayaki_icon_background in hayaki_brand.xml}"
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT

art() {
    case $from in
        pinned) git -C "$ios" show "$revision:$1" ;;
        --worktree) cat "$ios/$1" ;;
        *) echo "Unknown option: $from" >&2; return 1 ;;
    esac
}
icons=App/Resources/Assets.xcassets/AppIcon.appiconset
art docs/assets/app-icon/foreground.png > "$temp/foreground.png"
art "$icons/AppIcon-Tinted.png" > "$temp/tinted.png"
art "$icons/AppIcon.png" > "$temp/light.png"
art "$icons/AppIcon-Dark.png" > "$temp/dark.png"

# The middle 72dp of an adaptive icon's 108dp viewport is visible at rest. The mark is drawn at 88%
# of its iOS size there, which leaves it room inside a round mask.
adaptive() {
    magick "$1" -resize 253x253 -background none -gravity center -extent 432x432 \
        -strip -define png:exclude-chunks=date,time "$2"
}
mkdir -p "$res/mipmap-xxxhdpi" "$res/mipmap-night-xxxhdpi"
adaptive "$temp/foreground.png" "$res/mipmap-xxxhdpi/ic_launcher_foreground.png"
# The line is opaque; the seal inside its loop is an opening for the wallpaper colour.
magick "$temp/tinted.png" -colorspace Gray -level 65%,90% \
    -alpha copy -channel RGB -evaluate set 100% +channel "$temp/mask.png"
adaptive "$temp/mask.png" "$res/mipmap-xxxhdpi/ic_launcher_monochrome.png"

masked() {
    local source=$1 shape=$2 pixels=$3 output=$4
    magick "$source" -resize 384x384 \
        \( -size 384x384 xc:none -fill white -draw "$shape" \) \
        -alpha set -compose DstIn -composite -resize "${pixels}x${pixels}" -depth 8 -strip -define png:exclude-chunks=date,time "$output"
}
square='roundrectangle 0,0 383,383 86,86'
circle='circle 191.5,191.5 191.5,0'
masked "$temp/light.png" "$square" 384 "$res/mipmap-xxxhdpi/hayaki_mark.png"
masked "$temp/dark.png" "$square" 384 "$res/mipmap-night-xxxhdpi/hayaki_mark.png"
# The round icon is what a launcher makes of the adaptive layers under a round mask.
magick -size 384x384 "xc:$ground" \( "$temp/foreground.png" -resize 338x338 \) \
    -gravity center -composite "$temp/round.png"
for entry in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
    dest="$res/mipmap-${entry%:*}"
    pixels=${entry#*:}
    masked "$temp/light.png" "$square" "$pixels" "$dest/ic_launcher.png"
    masked "$temp/round.png" "$circle" "$pixels" "$dest/ic_launcher_round.png"
done
