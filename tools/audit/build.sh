#!/usr/bin/env bash
# Compiles the app's plain-Java classes (those that use nothing from Android, as tests/run_core.sh does) with the
# lookup audit into the directory given (default: a new temporary one). Prints that directory.
set -euo pipefail
export LC_ALL=C.UTF-8
cd "$(dirname "$0")/../.."
OUT="${1:-$(mktemp -d)}"
mkdir -p "$OUT"
S=app/src/main/java/io/github/samaliyan/trilingo
javac -encoding UTF-8 -Xlint:all -Werror -d "$OUT" $(grep -L -e "^import android" -e "^import com.google" "$S"/*.java) \
  tools/audit/LookupAudit.java tools/audit/AuditFlags.java tools/audit/AuditTest.java
echo "$OUT"
