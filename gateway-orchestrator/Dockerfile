FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33 AS dependencies
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev

FROM node:26-alpine@sha256:5f34ae846dc28d3666d2929d94301a3cf79ca946c36f467525ee869dfb171e33
ENV NODE_ENV=production
WORKDIR /app
RUN apk add --no-cache su-exec
COPY --from=dependencies /app/node_modules ./node_modules
COPY --chown=node:node . .
COPY --chown=root:root docker-entrypoint.sh /usr/local/bin/awwal-gateway-entrypoint
RUN chmod 0755 /usr/local/bin/awwal-gateway-entrypoint && \
    mkdir -p /var/lib/awwal /run/awwal-runtime-identity && \
    chown node:node /var/lib/awwal
EXPOSE 3000
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:3000/healthz').then(r=>{if(!r.ok)process.exit(1)}).catch(()=>process.exit(1))"
ENTRYPOINT ["/usr/local/bin/awwal-gateway-entrypoint"]
CMD ["node", "server.js"]
