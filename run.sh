#!/usr/bin/env bash
set -euo pipefail

app_dir="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
app_java_home="${JAVA_HOME:-}"
if [[ ! -x "${app_java_home}/bin/java" ]] ||
   ! "${app_java_home}/bin/java" -version 2>&1 | head -1 | grep -Eq 'version "25([.]|\")'; then
  app_java_home="${HOME}/.sdkman/candidates/java/25.0.3-tem"
fi
if [[ ! -x "${app_java_home}/bin/java" ]]; then
  echo "Set JAVA_HOME to a JDK 25 installation." >&2
  exit 1
fi

export JAVA_HOME="${app_java_home}"
export PATH="${JAVA_HOME}/bin:${PATH}"
export MAVEN_OPTS="${MAVEN_OPTS:-} --add-modules=jdk.incubator.vector -Xmx2g"

exec mvn -q -f "${app_dir}/pom.xml" compile exec:java
