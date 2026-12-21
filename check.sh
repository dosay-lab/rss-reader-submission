#!/bin/sh
set -eu
cd "$(dirname "$0")"
exec java -jar app/rss-reader.jar --submission.action=check
