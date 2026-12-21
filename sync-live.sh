#!/bin/sh
set -eu
cd "$(dirname "$0")"
[ -f submission-data/books.mv.db ] || { echo 'Run start.sh first'; exit 1; }
java -jar app/rss-reader.jar --submission.action=sync-live
exec java -jar app/rss-reader.jar --submission.action=check
