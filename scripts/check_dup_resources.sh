#!/bin/bash
# check_dup_resources.sh
# Detects duplicate resource file names across modules and fails with a non-zero exit code if any are found
# Usage: bash scripts/check_dup_resources.sh [project_root]

set -euo pipefail

ROOT="${1:-$(cd "$(dirname "$0")/.." && pwd)}"

RED='\033[0;31m'
GREEN='\033[0;32m'
NC='\033[0m'

echo "=== Duplicate resource file name check ==="
echo "Project root: $ROOT"
echo ""

# A single find + awk pass does all checks, avoiding per-file subprocesses
# awk prints duplicate info, and the last line is "DUP:0" or "DUP:1"
result=$(find "$ROOT" \
  \( -path "*/src/main/res/layout/*" \
  -o -path "*/src/main/res/layout-*/*" \
  -o -path "*/src/main/res/drawable/*" \
  -o -path "*/src/main/res/drawable-*/*" \
  -o -path "*/src/main/res/anim/*" \
  -o -path "*/src/main/res/anim-*/*" \
  -o -path "*/src/main/res/menu/*" \
  -o -path "*/src/main/res/menu-*/*" \
  -o -path "*/src/main/res/xml/*" \
  -o -path "*/src/main/res/xml-*/*" \) \
  -not -path "*/build/*" \
  -type f | \
awk -v root="$ROOT/" '
  {
    # Strip the root prefix
    path = $0
    sub(root, "", path)
    # path = module/src/main/res/<type[-qualifier]>/filename.ext
    n = split(path, parts, "/")
    if (n < 6) next
    module = parts[1]
    resDir = parts[5]
    file = parts[n]
    # Resource type: strip qualifiers such as -hdpi/-v21
    sub(/-.*/, "", resDir)
    # File name: strip the last . and the extension after it
    sub(/\.[^.]*$/, "", file)
    # Dedupe by module:resDir:name (multiple dpi dirs in one module count once)
    key = module "\t" resDir "\t" file
    if (key in seen) next
    seen[key] = 1
    rkey = resDir "\t" file
    if (rkey in modules) {
      modules[rkey] = modules[rkey] "\n" module
      count[rkey]++
    } else {
      modules[rkey] = module
      count[rkey] = 1
      order[++total] = rkey
    }
  }
  END {
    # Group by resource type
    split("layout,drawable,anim,menu,xml", typeList, ",")
    found = 0
    for (ti = 1; ti <= 5; ti++) {
      t = typeList[ti]
      header = 0
      for (i = 1; i <= total; i++) {
        rkey = order[i]
        if (count[rkey] < 2) continue
        split(rkey, rp, "\t")
        if (rp[1] != t) continue
        if (!header) {
          printf "[ERROR] Duplicate %s file names:\n", t
          header = 1
        }
        printf "  %s\n", rp[2]
        nm = split(modules[rkey], marr, "\n")
        for (j = 1; j <= nm; j++) {
          printf "    -> %s\n", marr[j]
        }
        found = 1
      }
      if (header) printf "\n"
    }
    printf "DUP:%d\n", found
  }
')

# Print the results (dropping the trailing DUP:x marker line)
echo "$result" | sed '$d'

echo "────────────────────────────────"
if echo "$result" | tail -1 | grep -q "DUP:1"; then
  echo -e "${RED}Check failed: duplicate resource file names found across modules. Please rename them and retry.${NC}"
  exit 1
else
  echo -e "${GREEN}Check passed: no duplicate resource file names found.${NC}"
  exit 0
fi
