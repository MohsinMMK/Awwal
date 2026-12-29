FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev

FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33
ENV NODE_ENV=production
WORKDIR /app
RUN apk add --no-cache su-exec
COPY --from=deps /app/node_modules ./node_modules
COPY . .
COPY --chown=root:root docker-entrypoint.sh /usr/local/bin/awwal-cloud-entrypoint
RUN chmod 0755 /usr/local/bin/awwal-cloud-entrypoint && mkdir -p /run/awwal-cloud-runtime-keys
EXPOSE 3010
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:3010/healthz').then(r=>{if(!r.ok)process.exit(1)}).catch(()=>process.exit(1))"
ENTRYPOINT ["/usr/local/bin/awwal-cloud-entrypoint"]
CMD ["node", "server.js"]
