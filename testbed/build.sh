#!/usr/bin/env bash
# Build the apps fetched by fetch.sh, without running their tests. Needs Java 21, Maven and Docker.
#
#   testbed/build.sh                  # all apps
#   testbed/build.sh jpetstore-6      # only the named apps
set -euo pipefail

cd "$(dirname "$0")"

build() {
  case "$1" in
    jpetstore-6 | spring-petclinic)
      ./mvnw -B -q -DskipTests package
      ;;
    sample.daytrader8)
      # The war plugin version this app uses (2.2) does not run on Java 21.
      mvn -B -q -DskipTests compile org.apache.maven.plugins:maven-war-plugin:3.4.0:war
      ;;
    sample.plantsbywebsphere)
      mvn -B -q -DskipTests package
      ;;
    acmeair)
      # Gradle 2.6 needs Java 8. The WebSphere eXtreme Scale module is left out: its IBM library is not public.
      docker run --rm -u "$(id -u):$(id -g)" -e GRADLE_USER_HOME=/app/.gradle-home -v "$PWD:/app" -w /app \
        eclipse-temurin:8-jdk bash ./gradlew -q -Pservice=morphia :acmeair-webapp:assemble :acmeair-loader:assemble
      ;;
    *)
      echo "No build known for $1" >&2
      return 2
      ;;
  esac
}

if [ $# -eq 0 ]; then
  # shellcheck disable=SC2046
  set -- $(awk '!/^#/ && NF { print $1 }' apps.txt)
fi

failed=0
for name in "$@"; do
  if [ ! -d "apps/$name" ]; then
    echo "$name: not fetched, run testbed/fetch.sh first" >&2
    failed=1
  elif (cd "apps/$name" && build "$name"); then
    echo "$name: built"
  else
    echo "$name: FAILED" >&2
    failed=1
  fi
done
exit "$failed"
