# Каталог аудиокниг — образ для amd64 и arm64 (в т.ч. Raspberry Pi 4)
FROM node:20-alpine

# Сборка better-sqlite3 (нативный модуль)
RUN apk add --no-cache python3 make g++

WORKDIR /app

COPY package.json ./
RUN npm install --omit=dev

COPY server.js ./
COPY db.js ./
COPY scripts ./scripts/
COPY public ./public/
RUN mkdir -p /data

ENV NODE_ENV=production
ENV PORT=3000
ENV DATA_DIR=/data

EXPOSE 3000

CMD ["node", "server.js"]
