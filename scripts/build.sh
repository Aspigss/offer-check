#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
npm --prefix frontend ci --no-audit --no-fund
npm --prefix frontend run build
mvn -B -ntp -f backend/pom.xml clean package
echo 'Built backend/target/offer-check.jar'
