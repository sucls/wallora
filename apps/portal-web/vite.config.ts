import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 开发态把 /api 与 /files 代理到本地服务端；默认 8080，可用 VITE_PROXY_TARGET 覆盖
const proxyTarget = process.env.VITE_PROXY_TARGET ?? 'http://localhost:8080';

const proxy = {
  '/api': { target: proxyTarget, changeOrigin: true },
  '/files': { target: proxyTarget, changeOrigin: true },
};

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy,
  },
  preview: {
    port: 5173,
    proxy,
  },
});
