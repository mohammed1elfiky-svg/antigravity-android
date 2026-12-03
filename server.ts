import express from 'express';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer as createViteServer } from 'vite';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;
const HOST = '0.0.0.0';
const SERVER_VERSION = '1.0.0';

interface McpServerConfig {
  command?: string;
  args?: string[];
  env?: Record<string, string>;
  url?: string;
  headers?: Record<string, string>;
  disabled?: boolean;
}

const startedAt = Date.now();
const mcpServers = new Map<string, McpServerConfig>();

async function startServer() {
  const app = express();
  app.use(express.json());

  // Core Antigravity Bridge API routes
  app.get('/api/health', (_req, res) => {
    res.json({
      status: 'ok',
      version: SERVER_VERSION,
      port: PORT,
      uptime_seconds: Number(((Date.now() - startedAt) / 1000).toFixed(2)),
      active_tasks: 0,
      total_sessions: 0,
    });
  });

  app.get('/api/workspaces', (_req, res) => {
    const raw = process.env.ALLOWED_WORKSPACES || '';
    const workspaces = raw
      .split(/[,:]/)
      .map((entry) => entry.trim())
      .filter(Boolean)
      .map((wsPath) => ({
        name: path.basename(wsPath) || wsPath,
        path: wsPath,
      }));
    res.json({ count: workspaces.length, workspaces });
  });

  app.get('/api/mcp', (_req, res) => {
    const servers: Record<string, McpServerConfig> = {};
    for (const [name, cfg] of mcpServers.entries()) {
      servers[name] = cfg;
    }
    res.json({
      servers,
      templates: ['github'],
    });
  });

  app.post('/api/mcp', (req, res) => {
    const body = req.body ?? {};
    const template = typeof body.template === 'string' ? body.template.trim() : '';
    const name = (typeof body.name === 'string' ? body.name.trim() : '') || (template === 'github' ? 'github' : '');

    if (!name) {
      res.status(400).json({ detail: 'Server name is required.' });
      return;
    }

    if (template === 'github') {
      mcpServers.set(name, {
        command: 'npx',
        args: ['-y', '@modelcontextprotocol/server-github'],
        env: body.github_token ? { GITHUB_PERSONAL_ACCESS_TOKEN: String(body.github_token) } : {},
        disabled: Boolean(body.disabled),
      });
    } else {
      mcpServers.set(name, {
        command: typeof body.command === 'string' ? body.command : undefined,
        args: Array.isArray(body.args) ? body.args.map(String) : undefined,
        env: body.env && typeof body.env === 'object' ? body.env : undefined,
        url: typeof body.url === 'string' ? body.url : undefined,
        headers: body.headers && typeof body.headers === 'object' ? body.headers : undefined,
        disabled: Boolean(body.disabled),
      });
    }

    res.status(201).json({ name, server: mcpServers.get(name) });
  });

  app.delete('/api/mcp/:name', (req, res) => {
    const { name } = req.params;
    if (!mcpServers.has(name)) {
      res.status(404).json({ detail: `MCP server '${name}' not found.` });
      return;
    }
    mcpServers.delete(name);
    res.json({ deleted: true, name });
  });

  const isProd = process.env.NODE_ENV === 'production';

  if (!isProd) {
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        hmr: false,
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.join(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`Antigravity Launcher running on http://${HOST}:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
