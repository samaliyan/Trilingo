#!/usr/bin/env bash
# Live lookup audit: looks the words up through the app's own pipeline and writes OUT_DIR/lookups.jsonl,
# OUT_DIR/status.json and OUT_DIR/report.md. Makes real requests (about one a second per service) unless
# --fake tests/fixtures is given.
#   bash tools/audit/run_audit.sh OUT_DIR [--words FILE] [--max-minutes N] [--pictures dry|search] [--fake DIR] ...
set -euo pipefail
export LC_ALL=C.UTF-8
cd "$(dirname "$0")/../.."
OUT="${1:-audit-out}"
shift || true
CLS="$(mktemp -d)"
bash tools/audit/build.sh "$CLS" > /dev/null
mkdir -p "$OUT"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 \
  -cp "$CLS" io.github.samaliyan.trilingo.LookupAudit --out "$OUT" "$@"
python3 tools/audit/report.py "$OUT/lookups.jsonl" "$OUT/status.json" > "$OUT/report.md"
echo "report: $OUT/report.md"
