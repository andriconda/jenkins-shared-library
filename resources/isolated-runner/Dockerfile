# Default image for isolatedRun: JDK 17 + Maven + make.
# Base is pinned by digest so a re-pointed upstream tag cannot change what hooks run on.
FROM maven:3.9-eclipse-temurin-17@sha256:1a352420f7aba21f5ad08df31bab55f74c013fb491f1ae8ab1dd7ff9ed698584

RUN apt-get update \
 && apt-get install -y --no-install-recommends make \
 && rm -rf /var/lib/apt/lists/*

# Skip the base image's entrypoint, which tries to write to /root/.m2 (not writable for the job uid).
ENTRYPOINT []
CMD ["sh"]
