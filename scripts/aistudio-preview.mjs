import http from 'node:http';

const port = 3000;
const host = '0.0.0.0';

const html = `<!doctype html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>A10 Web Server — Android Project</title>
  <style>
    body { margin: 0; font-family: system-ui, -apple-system, sans-serif; background: #0f172a; color: #f8fafc; padding: 32px; }
    .box { max-width: 680px; margin: 0 auto; background: #1e293b; border: 1px solid #334155; border-radius: 12px; padding: 24px; }
    h1 { margin: 0 0 8px 0; font-size: 22px; }
    p { color: #cbd5e1; line-height: 1.6; }
    code { background: #0f172a; padding: 2px 6px; border-radius: 4px; color: #93c5fd; }
  </style>
</head>
<body>
  <div class="box">
    <h1>A10 Web Server (Android Project)</h1>
    <p><strong>Alpha 10 Dev Studio</strong> &bull; Package ID: <code>com.alpha10.webserver</code></p>
    <p>This repository contains the native Android (Kotlin + Jetpack Compose + NDK/CMake) project and GitHub Actions workflows (<code>android-build.yml</code>, <code>nginx-build.yml</code>, <code>php-build.yml</code>, <code>apache-build.yml</code>, <code>mariadb-build.yml</code>).</p>
    <p>Native binaries and APKs are compiled on GitHub Actions, not inside the AI Studio browser preview container.</p>
  </div>
</body>
</html>`;

const server = http.createServer((req, res) => {
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(html);
});

server.listen(port, host, () => {
  console.log(`A10 Web Server preview info listening on http://${host}:${port}`);
});

const shutdown = () => {
  server.close(() => process.exit(0));
};
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

