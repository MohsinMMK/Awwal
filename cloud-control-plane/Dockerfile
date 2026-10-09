FROM node:22-alpine@sha256:0a7108bf6c7bf5de370ffb1a3ed6be93d405b43ff159f681a8d18c0e2bc2e402 AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev

FROM node:22-alpine@sha256:0a7108bf6c7bf5de370ffb1a3ed6be93d405b43ff159f681a8d18c0e2bc2e402
ENV NODE_ENV=production
WORKDIR /app
RUN apk add --no-cache su-exec
COPY --from=deps /app/node_modules ./node_modules
COPY . .
COPY --chown=root:root docker-entrypoint.sh /usr/local/bin/awwal-cloud-entrypoint
RUN chmod 0755 /usr/local/bin/awwal-cloud-entrypoint && mkdir -p /run/awwal-cloud-runtime-keys
EXPOSE 3010
ENTRYPOINT ["/usr/local/bin/awwal-cloud-entrypoint"]
CMD ["node", "server.js"]
