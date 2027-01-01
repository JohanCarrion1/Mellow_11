#!/usr/bin/env bash
set -euo pipefail

version=$1
shift
if [[ "$1" == *.apk ]]; then
  marker="android-$(sed -n "s/^versionCode=//p" version.properties).properties"
  cp version.properties "$marker"
  set -- "$@" "$marker"
fi
tag="v$version"

ensure_release() {
  gh release view "$tag" >/dev/null 2>&1 ||
    gh release create "$tag" --target "$GITHUB_SHA" --prerelease \
      --title "Mellow $version" \
      --notes "Mellow para Android, Windows y Linux. Código fuente y licencia en https://github.com/$GITHUB_REPOSITORY/tree/$tag."
}

for attempt in 1 2 3 4; do
  if ensure_release && gh release upload "$tag" "$@" --clobber; then
    exit 0
  fi
  if [[ "$attempt" -lt 4 ]]; then sleep "$((attempt * 5))"; fi
done
exit 1
