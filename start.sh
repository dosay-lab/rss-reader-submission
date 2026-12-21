#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ ! -f submission-data/books.mv.db ]; then
 [ ! -e submission-data ] || { echo 'Partial DB exists - stopped'; exit 1; }
 sh ./setup.sh
else
 java -jar app/rss-reader.jar --submission.action=sync-live
fi
echo 'Open http://127.0.0.1:18085/ and enter STOP in this terminal to finish.'
exec java -jar app/rss-reader.jar --submission.action=view
