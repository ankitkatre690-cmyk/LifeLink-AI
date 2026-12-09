# LIFE-LINK backend — Bun + SQLite (bun:sqlite), zero npm dependencies.
#
# Build (from the server/ folder):
#   docker build -t lifelink-server .
# Run with a persistent volume for the database and audio evidence:
#   docker run -d -p 8090:8090 -v lifelink-data:/data \
#     -e PIN_PEPPER=change-me lifelink-server
FROM oven/bun:1-alpine

WORKDIR /app

# no runtime dependencies, so only the source is needed
COPY package.json tsconfig.json ./
COPY src ./src
COPY public ./public

# /data holds the SQLite database and the evidence audio, so it survives
# container rebuilds. The code writes evidence next to the DB's data dir.
RUN mkdir -p /data && ln -s /data /app/data

ENV HOST=0.0.0.0 \
    PORT=8090 \
    DATA_DIR=/data

EXPOSE 8090
VOLUME ["/data"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8090/api/health > /dev/null || exit 1

CMD ["bun", "run", "src/server.ts"]
