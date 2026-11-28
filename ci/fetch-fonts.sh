#!/usr/bin/env bash
# JetBrains Mono + Space Grotesk + IBM Plex Sans Arabic (SIL OFL) from google/fonts, cut to
# static weights into app/src/main/res/font. Used by the build and device-test workflows; if it
# fails the app falls back to the system faces.
set -e
python3 -m pip install --quiet --user --break-system-packages fonttools || python3 -m pip install --quiet --user fonttools
mkdir -p app/src/main/res/font fontsrc
base=https://raw.githubusercontent.com/google/fonts/main/ofl
curl -fsSL -o fontsrc/jbm.ttf "$base/jetbrainsmono/JetBrainsMono%5Bwght%5D.ttf"
curl -fsSL -o fontsrc/sg.ttf "$base/spacegrotesk/SpaceGrotesk%5Bwght%5D.ttf"
cut() { python3 -m fontTools.varLib.instancer "fontsrc/$1" "wght=$2" -o "app/src/main/res/font/$3.ttf"; }
cut jbm.ttf 400 jetbrains_mono_regular
cut jbm.ttf 500 jetbrains_mono_medium
cut jbm.ttf 700 jetbrains_mono_bold
cut sg.ttf 400 space_grotesk_regular
cut sg.ttf 500 space_grotesk_medium
cut sg.ttf 600 space_grotesk_semibold
# Arabic glyphs for both faces (static TTFs, no instancing needed).
for w in Regular:regular Medium:medium SemiBold:semibold Bold:bold; do
  curl -fsSL -o "app/src/main/res/font/ibm_plex_arabic_${w#*:}.ttf" "$base/ibmplexsansarabic/IBMPlexSansArabic-${w%%:*}.ttf" || echo "missing IBMPlexSansArabic-${w%%:*}"
done
ls -la app/src/main/res/font
echo "::notice title=Fonts::$(ls app/src/main/res/font | tr '\n' ' ')"
