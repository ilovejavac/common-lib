import argparse
from pathlib import Path
import re
import xml.etree.ElementTree as ET


parser = argparse.ArgumentParser(description="校验发布标签与所有模块的版本")
parser.add_argument("tag", help="正式版本标签，例如 v1.8.5")
arguments = parser.parse_args()
if not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", arguments.tag):
    parser.error("发布标签必须是 vX.Y.Z 格式")

version = arguments.tag[1:]
namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
pending = [Path("pom.xml")]
checked = set()
errors = []

while pending:
    pom = pending.pop()
    if pom in checked:
        continue
    checked.add(pom)
    project = ET.parse(pom).getroot()
    project_version = project.findtext("m:version", namespaces=namespace)
    parent_version = project.findtext("m:parent/m:version", namespaces=namespace)
    effective_version = project_version or parent_version
    if effective_version != version:
        errors.append(f"{pom}: version={effective_version!r}，标签要求 {version}")
    if pom == Path("pom.xml"):
        lib_version = project.findtext("m:properties/m:lib.version", namespaces=namespace)
        if lib_version != version:
            errors.append(f"{pom}: lib.version={lib_version!r}，标签要求 {version}")
    elif parent_version != version:
        errors.append(f"{pom}: parent.version={parent_version!r}，标签要求 {version}")
    for module in project.findall("m:modules/m:module", namespace):
        pending.append(pom.parent / module.text.strip() / "pom.xml")

if errors:
    raise SystemExit("\n".join(errors))
print(f"版本校验通过：{arguments.tag}，共 {len(checked)} 个项目")
