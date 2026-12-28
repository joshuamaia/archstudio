# syntax=docker/dockerfile:1
FROM node:24-alpine AS build
WORKDIR /src
# Optional corporate or antivirus certificates, trusted only while building. See infrastructure/docker/certs/README.md.
COPY --from=certs / /certs/
RUN cat /certs/*.crt > /extra-ca.pem 2>/dev/null || true
ENV NODE_EXTRA_CA_CERTS=/extra-ca.pem NG_CLI_ANALYTICS=false PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM nginx:1.29-alpine
# Security fixes published after the base image. The extra certificates only serve this download.
RUN --mount=type=bind,from=certs,target=/certs cp /etc/ssl/certs/ca-certificates.crt /tmp/ca.crt \
 && { cat /certs/*.crt >> /etc/ssl/certs/ca-certificates.crt 2>/dev/null || true; } \
 && apk upgrade --no-cache \
 && cat /tmp/ca.crt > /etc/ssl/certs/ca-certificates.crt && rm /tmp/ca.crt
COPY --from=nginx-config nginx.conf /etc/nginx/nginx.conf
COPY --from=nginx-config security-headers.conf /etc/nginx/security-headers.conf
COPY --from=build /src/dist/frontend/browser /usr/share/nginx/html
COPY --from=build /src/dist/frontend/3rdpartylicenses.txt /usr/share/nginx/html/3rdpartylicenses.txt
USER nginx
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --start-interval=1s --retries=5 \
  CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1
