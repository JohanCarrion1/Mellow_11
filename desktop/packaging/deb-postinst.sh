#!/bin/sh
set -eu

case "${1:-configure}" in
  configure)
    # Chromium uses this helper on Debian and Ubuntu when unprivileged user namespaces are restricted.
    sandbox='/opt/${sanitizedProductName}/chrome-sandbox'
    chown root:root "$sandbox"
    chmod 4755 "$sandbox"
    update-alternatives --install '/usr/bin/${executable}' '${executable}' '/opt/${sanitizedProductName}/${executable}' 100
    ;;
esac
