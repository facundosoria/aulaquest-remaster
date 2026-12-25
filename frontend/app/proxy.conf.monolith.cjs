// Everything under /api goes to the monolith (backend/), with no identity headers: the session is
// in its cookies and it checks the Origin of this dev server (http://localhost:4200 by default).
// Another address: MONOLITH_URL=http://<host>:8080 npm run dev:monolith
module.exports = {
  '/api': {
    target: process.env.MONOLITH_URL || 'http://localhost:8080',
    secure: false,
    changeOrigin: true,
    ws: true,
  },
};
