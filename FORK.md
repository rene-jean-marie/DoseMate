# Fork 2 — Web stats

The Stats tab leaves the phone. The app spins up a read-only HTTP server on the LAN; the stats
screen in the browser is the only stats surface.

- `applicationId` is `dev.rjm.dosething.webstats`, so it installs alongside the trunk.
- Stats nav item stays as a stub: server toggle, URL, copy/open.
- Read-only: the browser cannot log or edit.
- Access by random token in the path, reissued on every service start.
- Plain HTML/JS charts, no CDN, same dark palette as the app.
