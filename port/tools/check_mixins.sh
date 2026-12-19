#!/usr/bin/env bash
# Check mixin targets of the ported mod against the jars it builds against.
# Usage: port/tools/check_mixins.sh <classpath> [config.json...]
# <classpath> is a colon-separated list of jars/dirs (our built classes + Minecraft 26.4.1 + mods).
# Default configs: every *.mixins.json in fabric and common resources.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CP="${1:?usage: check_mixins.sh <classpath> [config.json...]}"
shift || true
CONFIGS=("$@")
if [ ${#CONFIGS[@]} -eq 0 ]; then
  mapfile -t CONFIGS < <(find "$ROOT/fabric/src/main/resources" "$ROOT/common/src/main/resources" -maxdepth 1 -name '*.mixins.json' | sort)
fi
JAVAP="${JAVAP:-$ROOT/../tools/jdk-25/bin/javap}" python3 "$ROOT/port/tools/mixincheck.py" "$ROOT" "$CP" "${CONFIGS[@]}"
