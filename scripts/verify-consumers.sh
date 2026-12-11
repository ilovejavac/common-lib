#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -B -ntp install
mvn -B -ntp -f scripts/compatibility/consumer/pom.xml clean verify
mvn -B -ntp -f scripts/compatibility/mixed/pom.xml clean verify
python3 - <<'PY'
from pathlib import Path
from zipfile import ZipFile
import xml.etree.ElementTree as ET

for sample, expected in [("consumer", 1), ("mixed", 2)]:
    target = Path("scripts/compatibility") / sample / "target"
    suites = [ET.parse(path).getroot() for path in (target / "surefire-reports").glob("TEST-*.xml")]
    assert sum(int(suite.get("tests")) for suite in suites) == expected, sample
    assert all(int(suite.get("skipped")) == 0 for suite in suites), sample
    for archive in target.glob("*.jar"):
        with ZipFile(archive) as jar:
            assert not any("TestOnlyEntity" in name or "CompilationTest" in name for name in jar.namelist()), archive
print("Consumer transitivity and mixed Java/Kotlin main/test lifecycle passed")
PY
