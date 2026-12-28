# Extra certificates for image builds

Some antivirus programs and corporate proxies inspect TLS connections with their own certificate authority. When that
happens, Maven and npm fail inside `docker compose build` with errors such as `PKIX path building failed` or
`UNABLE_TO_VERIFY_LEAF_SIGNATURE`.

Export that authority as a PEM file with the `.crt` extension and put it in this folder. It is trusted only by the build
stages and never reaches the final images. Files placed here are ignored by Git.

On Windows, `scripts/export-tls-inspection-ca.ps1 -Name "Norton"` exports the authorities whose name contains the text.
