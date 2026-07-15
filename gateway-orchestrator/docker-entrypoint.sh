#!/bin/sh
set -eu

source_dir=/run/awwal-identity
runtime_dir=/run/awwal-runtime-identity
mkdir -p "$runtime_dir"
if [ -d "$source_dir" ]; then
  for name in private.pem public.pem public.jwk cloud-jwks.json; do
    if [ -f "$source_dir/$name" ]; then
      cp "$source_dir/$name" "$runtime_dir/$name"
    fi
  done
fi
chown -R node:node "$runtime_dir"
chmod 0700 "$runtime_dir"
find "$runtime_dir" -type f -exec chmod 0600 {} \;

exec su-exec node:node "$@"
