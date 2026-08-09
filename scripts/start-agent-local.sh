#!/usr/bin/env sh
set -eu

REPO=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
: "${JAVA_HOME:?JAVA_HOME must point to JDK 17}"
"$JAVA_HOME/bin/java" -version 2>&1 | grep -q 'version "17\.' || {
  echo 'JDK 17 is required' >&2
  exit 1
}

if [ -n "${DASHSCOPE_API_KEY:-}" ]; then
  PROFILE=local
else
  PROFILE=local,agent-mock
fi

cd "$REPO"
exec mvn -P local -DskipTests=false -pl mall-portal -am spring-boot:run \
  "-Dspring-boot.run.profiles=$PROFILE"
