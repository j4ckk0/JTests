#!/usr/bin/env bash
# The small shop the project's tests drive (browser/src/test/java/org/jtools/jtests/browser/FixtureApplication.java),
# served on its own to try JTests on with nothing leaving the computer: a login, a home page, orders, a profile, on
# 127.0.0.1 only. The project's JDK runs it straight from its source: no build needed, only scripts/linux/setup.sh.
#   scripts/linux/fixture.local.sh               # http://127.0.0.1:18080/
#   scripts/linux/fixture.local.sh --port 18090
set -euo pipefail
project=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
java=$project/external/jdk/bin/java
[ -x "$java" ] || { echo "No JDK in external/jdk: run scripts/linux/setup.sh first." >&2; exit 1; }
exec "$java" "$project/browser/src/test/java/org/jtools/jtests/browser/FixtureApplication.java" "$@"
