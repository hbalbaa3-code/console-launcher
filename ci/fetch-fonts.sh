#!/usr/bin/env bash
# JetBrains Mono + Space Grotesk + IBM Plex Sans Arabic (SIL OFL) from google/fonts, cut to
# static weights into app/src/main/res/font. Used by the build and device-test workflows.
# Pinned to one google/fonts commit (a moving branch could rename or change a file), and any
# missing font fails: the app would otherwise ship silently with the system faces.
set -euo pipefail
FONTS_COMMIT=97b86ff6f36da243cc5de16185f9e82eebec2970
python3 -m pip install --quiet --user --break-system-packages "fonttools==4.55.0" || python3 -m pip install --quiet --user "fonttools==4.55.0"
mkdir -p app/src/main/res/font fontsrc
base=https://raw.githubusercontent.com/google/fonts/$FONTS_COMMIT/ofl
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
  curl -fsSL -o "app/src/main/res/font/ibm_plex_arabic_${w#*:}.ttf" "$base/ibmplexsansarabic/IBMPlexSansArabic-${w%%:*}.ttf"
done
for f in jetbrains_mono_regular jetbrains_mono_medium jetbrains_mono_bold space_grotesk_regular space_grotesk_medium \
  space_grotesk_semibold ibm_plex_arabic_regular ibm_plex_arabic_medium ibm_plex_arabic_semibold ibm_plex_arabic_bold; do
  [ -s "app/src/main/res/font/$f.ttf" ] || { echo "::error title=Fonts::$f.ttf is missing"; exit 1; }
done
ls -la app/src/main/res/font
echo "::notice title=Fonts::$(ls app/src/main/res/font | tr '\n' ' ')"
