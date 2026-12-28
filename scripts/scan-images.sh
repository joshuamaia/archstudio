#!/usr/bin/env sh
# Looks for known vulnerabilities in the images with Trivy (Apache-2.0). Fails on high and critical ones that have a fix.
cd "$(dirname "$0")/.."
code=0
for image in archstudio-backend archstudio-frontend; do
  # Certificates in infrastructure/docker/certs are for networks that inspect TLS.
  MSYS_NO_PATHCONV=1 docker run --rm \
    -v /var/run/docker.sock:/var/run/docker.sock \
    -v archstudio-trivy:/root/.cache/trivy \
    -v "$(pwd -W 2>/dev/null || pwd)/infrastructure/docker/certs:/certs:ro" \
    --entrypoint sh aquasec/trivy:0.77.0 -c \
    'cat /certs/*.crt >> /etc/ssl/certs/ca-certificates.crt 2>/dev/null
     trivy image --quiet --scanners vuln --ignore-unfixed --severity HIGH,CRITICAL --exit-code 1 "$0"' "$image" || code=1
done
exit $code
