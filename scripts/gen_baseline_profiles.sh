#!/usr/bin/env bash
# Collects the startup / baseline profile into app/src/main/baselineProfiles/.
#
# How it works: clear the ART runtime profile -> cold start once -> dump the classes and methods recorded during that start.
# AGP 8.13 automatically picks up these two files from src/<sourceSet>/baselineProfiles/ (MergeStartupProfileTask /
# MergeArtProfileTask filter by file name); no androidx.baselineprofile plugin or Gradle changes needed.
#
# Must be collected from an **unobfuscated** build (debug buildType, isMinifyEnabled=false):
# the profile holds original class names, and R8 rewrites them with that build's mapping. Collecting on a release build yields obfuscated names,
# which all stop matching as soon as the mapping changes in the next build.
#
# Prerequisite: the package on the device is logged in with real data. When logged out, MainActivity redirects to login and the first-screen path isn't captured.
# Collection doesn't reinstall or clear user data.
#
# Profiles bundled with libraries (androidx / okhttp / coil / compose etc., in baseline-prof.txt at the
# AAR root) are merged automatically by MergeArtProfileTask,
# so storing them again is pure redundancy. The script scans the Gradle cache and removes them **by exact class name**, not by package prefix,
# because within one androidx group some modules ship a profile and some don't (e.g. datastore doesn't),
# and prefix filtering would wrongly drop classes nobody else covers.
# Note: this only shrinks the text in the repo; the final baseline.prof is unchanged (AGP dedupes when merging anyway).
#
# Usage: scripts/gen_baseline_profiles.sh [-s <serial>] [-p <package>] [-w <wait_seconds>] [-r]
#   -r  force a rescan of library profiles (use after changing dependencies; otherwise the cache under build/ is reused)

set -euo pipefail

PKG="com.example.mosavi" # placeholder application ID; pass -p for your own
ACTIVITY="io.mosavi.android.MainActivity"
WAIT=12
SERIAL=""
REFRESH_AAR=0

while getopts "s:p:w:r" opt; do
  case "$opt" in
    s) SERIAL="$OPTARG" ;;
    p) PKG="$OPTARG" ;;
    w) WAIT="$OPTARG" ;;
    r) REFRESH_AAR=1 ;;
    *) echo "usage: $0 [-s serial] [-p package] [-w wait_seconds] [-r]" >&2; exit 1 ;;
  esac
done

ADB=(adb)
[ -n "$SERIAL" ] && ADB=(adb -s "$SERIAL")

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT_DIR="$ROOT/app/src/main/baselineProfiles"
# Raw line set of library profiles; a build artifact, not committed
AAR_LINES="$ROOT/build/aar-profile-lines.txt"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

# Packages excluded from the profile: debug-only dependencies that don't exist in release, plus packages
# of SDKs this repository doesn't ship (an older install on the device can still have them loaded).
# Compare the two runtime classpaths after changing dependencies to update it:
#   ./gradlew -q :app:dependencies --configuration releaseRuntimeClasspath
#   ./gradlew -q :app:dependencies --configuration debugRuntimeClasspath
# Currently only compose-ui-tooling is debug-only.
# Anchored to the class name at line start, so other methods whose signatures reference these types aren't hit.
EXCLUDE='^\[*[HSP]*L(com/squareup/okhttp/|com/android/volley/|com/github/ybq/|com/google/auto/|org/jsoup/|androidx/compose/ui/tooling/)'

# Extract the raw lines of the baseline profiles bundled with each AAR on releaseRuntimeClasspath.
# Only coordinates on this classpath are scanned, not the whole Gradle cache: the cache mixes in AARs from other projects,
# and deduping against them would drop entries nothing in this project actually covers.
build_aar_line_set() {
  local cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
  local coords="$TMP/coords.txt"
  mkdir -p "$(dirname "$AAR_LINES")"
  if [ ! -d "$cache" ]; then
    echo "!! Gradle cache not found ($cache), skipping library dedup" >&2
    : > "$AAR_LINES"
    return
  fi
  echo "==> Resolving releaseRuntimeClasspath and scanning library profiles (slow the first time; results cached under build/)"
  # The resolved versions are required: the Gradle cache often keeps several old versions of the same artifact,
  # and scanning whole group/artifact dirs would include old versions' profiles, which list methods the new version lacks;
  # deduping against those wrongly removes real hot methods we collected (measured: 3500+ extra lines removed).
  ( cd "$ROOT" && ./gradlew -q :app:dependencies --configuration releaseRuntimeClasspath ) 2>/dev/null |
    sed -E 's/^[| +\\-]*//; s/ \((\*|n|c)\)$//' |
    awk -F' -> ' 'NF==2 { split($1, a, ":"); print a[1] ":" a[2] ":" $2; next } { print }' |
    grep -E '^[a-zA-Z0-9_.-]+:[a-zA-Z0-9_.-]+:[0-9][a-zA-Z0-9_.+-]*$' | sort -u > "$coords"
  echo "    $(wc -l < "$coords" | tr -d ' ') prod dependency coordinates"
  # The entry name is fixed: in practice all 73 AARs with a profile in the cache keep it at the archive root,
  # so there's no need to probe paths with unzip -l first; the cache layout also has a fixed depth <group>/<artifact>/<version>/<sha1>/x.aar,
  # so a glob suffices instead of find. Saves ~750 process launches.
  while IFS=: read -r g a v; do
    for aar in "$cache/$g/$a/$v"/*/*.aar; do
      # In bash an unmatched glob stays literal; this -f filters it out (the script's shebang is bash)
      [ -f "$aar" ] || continue
      # unzip -p doesn't add a newline: if an AAR profile's last line has no newline, it fuses with the next AAR's first line
      # (observed e.g. `...)V# Baseline profiles for androidx.appcompat`), so add an echo after each.
      { unzip -p "$aar" baseline-prof.txt 2>/dev/null || true; echo; }
    done
  done < "$coords" |
    # Keep only concrete profile entries: comment lines, blank lines and the AAR's wildcard entries (Landroidx/foo/*;)
    # are excluded from line comparison. Wildcards are expanded by AGP's expandArtProfileWildcards, which our exact-key
    # matching can't handle, so keeping them would only cause false matches. Under-deduping is safe; over-deduping removes real hot methods.
    # The trailing `|| : >`: under set -euo pipefail, grep returning 1 on no match would kill the script right here, after
    # the profile was cleared, the cold start done, ${WAIT}s waited and the dump taken, wasting the whole run.
    # Falling back to an empty set is fine; filter_merged_in then behaves like cat (no dedup, the safe direction).
    grep -E '^\[*[HSP]*L' | grep -v '[*#]' | sort -u > "$AAR_LINES" || : > "$AAR_LINES"
  echo "    libraries contribute $(wc -l < "$AAR_LINES" | tr -d ' ') lines"
}

# Filters out stdin lines that have **the same signature and no higher hotness** than a library profile line.
# Must compare line by line, not by class name: an AAR declaring X doesn't mean it lists X.foo(),
# and deduping by class name would also remove hot methods we collected that the AAR doesn't cover.
# Hotness flags (H/S/P) have union semantics, so a line is redundant only when our flags are a subset of the AAR's.
# When AAR_LINES is empty or missing, getline returns -1 immediately, aar is an empty table and every line is printed, equivalent to cat,
# so no second if/else code path is needed.
filter_merged_in() {
  awk -v f="$AAR_LINES" '
    function flags(s,  t) { if (match(s, /^\[*[HSP]+L/)) { t = substr(s, RSTART, RLENGTH - 1); gsub(/\[/, "", t); return t } return "" }
    function key(s,   k)  { k = s; sub(/^\[*[HSP]*/, "", k); return k }
    BEGIN { while ((getline l < f) > 0) aar[key(l)] = aar[key(l)] flags(l) }
    {
      k = key($0)
      if (!(k in aar)) { print; next }
      mine = flags($0)
      for (i = 1; i <= length(mine); i++)
        if (index(aar[k], substr(mine, i, 1)) == 0) { print; next }
    }
  '
}

echo "==> Clearing profile and cold starting $PKG"
"${ADB[@]}" shell pm art clear-app-profiles "$PKG"
"${ADB[@]}" shell am force-stop "$PKG"
"${ADB[@]}" shell am start -W -n "$PKG/$ACTIVITY" | grep -E "TotalTime|LaunchState"

echo "==> Waiting for the first screen to load (${WAIT}s)"
"${ADB[@]}" shell "sleep $WAIT"

echo "==> dump profile"
"${ADB[@]}" shell "cmd package dump-profiles --dump-classes-and-methods $PKG" >/dev/null
"${ADB[@]}" shell "cat /data/misc/profman/${PKG}-primary.prof.txt" > "$TMP/raw.txt"
echo "    raw: $(wc -l < "$TMP/raw.txt") lines"

if grep -qE '^\[*[HSP]*L[a-z]/' "$TMP/raw.txt"; then
  echo "!! Obfuscated class names detected (like La/b;): the collected build isn't a debug buildType, output is unusable" >&2
  exit 1
fi

# Class lines: no hotness prefix, no "->"; method lines: H/S/P prefix + "->"
grep -E '^\[*L[^ ]*;$'      "$TMP/raw.txt" | grep -vE "$EXCLUDE" | sort -u > "$TMP/classes.raw"
grep -E '^[HSP]+L.*->'      "$TMP/raw.txt" | grep -vE "$EXCLUDE" | sort -u > "$TMP/methods.raw"

[ "$REFRESH_AAR" = 1 ] && rm -f "$AAR_LINES"
[ -s "$AAR_LINES" ] || build_aar_line_set

filter_merged_in < "$TMP/classes.raw" > "$TMP/classes.dedup"
filter_merged_in < "$TMP/methods.raw" > "$TMP/methods.dedup"
echo "    Already covered by libraries, removed: $(( $(wc -l < "$TMP/classes.raw") - $(wc -l < "$TMP/classes.dedup") )) classes, $(( $(wc -l < "$TMP/methods.raw") - $(wc -l < "$TMP/methods.dedup") )) methods"

mkdir -p "$OUT_DIR"
# The startup profile is only used for in-dex class reordering (DexMergingTask only reads classes), and **is not deduped against libraries**:
# AAR-bundled profiles only go into MergeArtProfileTask, not MergeStartupProfileTask.
# In practice the merged_startup_profile/ output is identical to this file line by line, so removed classes have no other source
# and the dex reordering info would be lost for good.
cp "$TMP/classes.raw" "$OUT_DIR/startup-prof.txt"
cat "$TMP/classes.dedup" "$TMP/methods.dedup" > "$OUT_DIR/baseline-prof.txt"

echo "==> Writing to $OUT_DIR"
echo "    startup-prof.txt  $(wc -l < "$OUT_DIR/startup-prof.txt") lines"
echo "    baseline-prof.txt $(wc -l < "$OUT_DIR/baseline-prof.txt") lines"
echo "    of which io.mosavi.android.*: $(grep -cE '^\[*[HSP]*Lio/mosavi/android' "$OUT_DIR/baseline-prof.txt")"
echo "Then: ./gradlew :app:assembleDebug && scripts/prune_baseline_profiles.py . <debug apk> --dry-run"
echo "Verify: ./gradlew :app:compileReleaseArtProfile"
