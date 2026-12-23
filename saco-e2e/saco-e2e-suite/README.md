# SACO browser E2E suite

Playwright tests for the SACO React console. Start the app first with `bash start.sh` in the repository root.

## Install

From the repository root:

```
cd saco-e2e/saco-e2e-suite
npm install
npx playwright install chromium
SACO_URL=http://localhost:3001 npm test
```

Without `SACO_URL` the tests look for the console on port 3000, where Docker and the
`start.sh` in `saco_full_build_repaired` put it.

For screenshots/traces of failures: `npx playwright show-report`. Results are written to `test-results` and `playwright-report` in this folder.

## Scope

50 browser tests covering the start page, navigation, experiment setup, API error messages, job
submission, the result page and its seven charts, SVG export, workload CSV
import, trace import with made-up rows, repeating experiment files, the teaching mode, the weight sliders, light and dark mode, browser storage, a one-seed run of all three algorithms, mobile layout,
keyboard landmarks and endpoint availability.

The tests start real optimiser jobs and save test data in the browser's local
storage only. They do not change project files. WebSocket delivery, several
tabs at once, other browsers and full accessibility audits are not covered.
Passing tests check the UI workflow, not the correctness of the algorithm.
