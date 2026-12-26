# The image that runs a packaged application, see docs/running.md. Build it from the root of the repository:
#   docker build --file node/Dockerfile --tag hexagon-node .
FROM node:24-slim

WORKDIR /hexagon
COPY LICENSE ./
COPY schema schema
COPY ui ui
COPY node node
RUN cd node && npm ci --omit=dev --ignore-scripts --no-audit --no-fund && npm cache clean --force

# An environment that runs an image reaches it from outside and reads its log by a program.
ENV NODE_ENV=production LISTEN=all PORT=8080 HEALTH_PORT=8081 LOG_FORMAT=json
EXPOSE 8080 8081

# The user "node" of the base image by its number, so that Kubernetes can see that it is not root.
USER 1000
WORKDIR /application
CMD ["node", "/hexagon/node/start/src/run/main.ts", "/application"]
