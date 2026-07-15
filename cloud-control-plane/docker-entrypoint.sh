#!/bin/sh
set -eu

source_dir=/run/awwal-cloud-keys
runtime_dir=/run/awwal-cloud-runtime-keys
mkdir -p "$runtime_dir"
if [ -d "$source_dir" ]; then
  for name in pairing-private.pem pairing-public.pem pairing-public.jwk previous-jwks.json; do
    if [ -f "$source_dir/$name" ]; then
      cp "$source_dir/$name" "$runtime_dir/$name"
    fi
  done
fi
chmod 0700 "$runtime_dir"
find "$runtime_dir" -type f -exec chmod 0600 {} \;
chown -R node:node "$runtime_dir"

exec su-exec node:node "$@"
