# Enterprise Platform Frontend

Vue 3 + TypeScript + Vite skeleton for Enterprise Platform. See the repository root
[README](../README.md) for the full Stage 0 setup and startup commands.

```bash
# from the repository root
pnpm install
pnpm dev
```

The dev server runs at <http://localhost:5173> and proxies `/api/*` to
<http://localhost:8080/*>. The placeholder home page calls
`/api/actuator/health` and shows the backend status.
