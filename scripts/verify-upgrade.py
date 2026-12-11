import json
from pathlib import Path
import struct
import xml.etree.ElementTree as ET
from zipfile import ZipFile


root = Path(__file__).resolve().parents[1]
namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
project = ET.parse(root / "pom.xml").getroot()
version = project.findtext("m:version", namespaces=namespace)
results = []
errors = []
for module in project.findall("m:modules/m:module", namespace):
    directory = root / module.text
    target = directory / "target"
    suites = [ET.parse(report).getroot() for report in sorted((target / "surefire-reports").glob("TEST-*.xml"))]
    counts = {key: sum(int(suite.get(key, "0")) for suite in suites) for key in ["tests", "failures", "errors", "skipped"]}
    skipped = [{"test": case.get("classname") + "." + case.get("name"), "reason": case.find("skipped").get("message")}
               for suite in suites for case in suite.findall("testcase") if case.find("skipped") is not None]
    if counts["failures"] or counts["errors"]:
        errors.append(f"{module.text}: failing tests {counts}")
    test_classes = {str(path.relative_to(target / "test-classes")) for path in (target / "test-classes").rglob("*.class")}
    jars = {}
    for classifier in ["", "-sources", "-javadoc"]:
        path = target / f"{module.text}-{version}{classifier}.jar"
        if not path.is_file():
            errors.append(f"Missing artifact: {path}")
            continue
        with ZipFile(path) as archive:
            entries = set(archive.namelist())
            if classifier == "":
                leaked = test_classes & entries
                if leaked:
                    errors.append(f"{module.text}: test classes in main jar: {sorted(leaked)}")
                for name in entries:
                    if name.endswith(".class"):
                        major = struct.unpack(">H", archive.read(name)[6:8])[0]
                        if major != 69:
                            errors.append(f"{module.text}: {name} targets class version {major}, expected JDK 25 (69)")
                embedded = f"META-INF/maven/io.github.ilovejavac/{module.text}/pom.xml"
                if embedded not in entries:
                    errors.append(f"{module.text}: missing published POM")
            if classifier == "-sources":
                for language in ["java", "kotlin"]:
                    source_root = directory / "src/main" / language
                    for source in source_root.rglob("*"):
                        if source.suffix in {".java", ".kt"} and str(source.relative_to(source_root)) not in entries:
                            errors.append(f"{module.text}: missing published source {source.relative_to(source_root)}")
                if any("src/test/" in name or name.endswith("Test.kt") or name.endswith("Test.java") for name in entries):
                    errors.append(f"{module.text}: test source in sources jar")
            jars[classifier or "main"] = {"bytes": path.stat().st_size, "entries": len(entries)}
    results.append({"module": module.text, **counts, "skippedDetails": skipped, "artifacts": jars})
totals = {key: sum(module[key] for module in results) for key in ["tests", "failures", "errors", "skipped"]}
report = {"version": version, "jdkClassVersion": 69, "totals": totals, "modules": results, "errors": errors}
output = root / "target/upgrade-verification.json"
output.parent.mkdir(exist_ok=True)
output.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n")
for module in results:
    print(f"{module['module']}: tests={module['tests']}, failures={module['failures']}, errors={module['errors']}, skipped={module['skipped']}, artifacts={len(module['artifacts'])}")
print(f"Totals: {totals}; report: {output}")
if errors:
    raise SystemExit("\n".join(errors))
