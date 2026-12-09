#!/usr/bin/env bash
# Unit tests of the lookup audit's flags, network pacing and harness (no network). Exit code != 0 on failure.
set -euo pipefail
export LC_ALL=C.UTF-8
cd "$(dirname "$0")/../.."
OUT="$(mktemp -d)"
bash tools/audit/build.sh "$OUT" > /dev/null
java -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$OUT" io.github.samaliyan.trilingo.AuditTest
