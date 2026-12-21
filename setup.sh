#!/bin/sh
set -eu
cd "$(dirname "$0")"
command -v java >/dev/null 2>&1 || { echo 'Java 21 required'; exit 1; }
[ -f app/rss-reader.jar ] || { echo 'Missing app/rss-reader.jar'; exit 1; }
[ ! -e submission-data ] && [ ! -e integrated-data ] || { echo 'Existing DB found; refusing init'; exit 1; }
java -jar app/rss-reader.jar --submission.action=init
java -jar app/rss-reader.jar --submission.action=import-self
java -jar app/rss-reader.jar --submission.action=sync-live
java -jar app/rss-reader.jar --submission.action=check
