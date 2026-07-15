FROM node:22-alpine@sha256:16e22a550f3863206a3f701448c45f7912c6896a62de43add43bb9c86130c3e2 AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev

FROM node:22-alpine@sha256:16e22a550f3863206a3f701448c45f7912c6896a62de43add43bb9c86130c3e2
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
