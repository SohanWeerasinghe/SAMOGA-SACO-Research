# SACO browser E2E suite

Tests were authored against the user-uploaded SACO React source (Oct 31, 2026). Run on your Mac with backend :8081 and frontend :3000 running.

## Install

From the SACO project root:

```
mkdir -p saco-e2e
unzip -oq "$HOME/Downloads/saco-e2e-suite.zip" -d saco-e2e
cd saco-e2e
npm install
npx playwright install chromium
npm test
```

For screenshots/traces of failures: `npx playwright show-report`. Results are written under `saco-e2e/test-results` and `saco-e2e/playwright-report`.

## Scope and caveats

18 browser-level checks for navigation, experiment configuration, API failure feedback, live job submission, results, seven chart panels and SVG export, workload CSV, browser storage persistence, a three-algorithm one-seed batch, mobile overflow, keyboard landmarks and endpoint availability. This suite creates browser-local test data and triggers real optimizer jobs. It does not overwrite project datasets or source files. Tests use isolated browser contexts per test. WebSocket delivery and concurrent multi-tab recovery are not certified by this suite; test 18 only probes a likely endpoint and reports its availability. Cross-browser testing and automated WCAG audits are not included. Tests can expose genuine bugs; do not assume all pass. Keep screenshots and traces for failures.

Some selectors may need updating if your local UI differs from the uploaded source. Do not weaken assertions to make failing tests pass. A test's success is not proof of algorithm correctness beyond the observed UI workflow.

Do not commit `node_modules`, test outputs, or browser binaries. Add `.gitignore` entries for `saco-e2e/node_modules/`, `saco-e2e/test-results/`, and `saco-e2e/playwright-report/` before committing test sources.
