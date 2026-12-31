#!/usr/bin/env bash
# Updates the website lists that ship with the app. They come from HaGeZi's DNS blocklists (GPLv3):
# https://github.com/hagezi/dns-blocklists. Each list keeps its own header, with its source, license, and version.
# The files are gzipped. They don't end in .gz, because the Android build unpacks files that do.
set -euo pipefail
out="$(cd "$(dirname "$0")/../.." && pwd)/app/src/main/assets/sites"
base=https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard
for pair in adult:nsfw social:social gambling:gambling.mini; do
  curl -fsSL "$base/${pair#*:}-onlydomains.txt" | gzip -9n > "$out/${pair%%:*}.list.new"
  mv "$out/${pair%%:*}.list.new" "$out/${pair%%:*}.list"
done
ls -l "$out"
