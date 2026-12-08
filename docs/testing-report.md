# Testing report
Run ./mvnw -B -ntp verify (MySQL required; CI provisions one). Local Maven dependency resolution was blocked by network; CI is necessary. Frontend lint/build passed during implementation; browser smoke script frontend/tests/enterprise_smoke.py requires Playwright Chromium and Vite. k6 scripts/enterprise-smoke.js is test-only and requires an authorized demo JWT. No test count, latency or throughput is claimed until CI or tool output establishes it. See pull request checks for actual results.

## Verified CI evidence
GitHub Actions run 48008456129 (first enterprise candidate, fdea615755189ec6676c67d4c6187c6e0afe5fbd): Maven verify BUILD SUCCESS; 56 tests, zero failures, errors or skips, including 12 new enterprise tests. Frontend npm ci, lint and build succeeded. The new browser smoke workflow exercises mock API data at 320, 390, 768 and 1440 CSS pixels; check the latest PR run for its result. Mock UI checks are not end-to-end real banking tests.

GitHub Actions [run 19](https://github.com/s70525261-lgtm/smartbank/actions/runs/48008868372) validated frontend layout and floating policy assistant with mocked API data at 320×640, 390×844, 768×1024 and 1440×900. [Run 20](https://github.com/s70525261-lgtm/smartbank/actions/runs/48009356820) passed Maven verify with 57 tests, 0 failures, 0 errors, 0 skips and the frontend suite; its log confirms 50 synthetic retrieval safety prompts checked. No production end-to-end or performance test was run.


[Run 23](https://github.com/s70525261-lgtm/smartbank/actions/runs/48012002712) passed 59 backend tests, zero failures/errors/skips, frontend lint/build and responsive smoke tests. New tests check registration into a selected institution, primary-key isolation of customers and accounts, cross-institution KYC access denial, distinct officer approval and high-risk email OTP on trusted devices.

[Run 24](https://github.com/s70525261-lgtm/smartbank/actions/runs/48012391366) passed 61 backend tests with zero failures/errors/skips and frontend CI. Added approved public-source generation/privacy and actual banking analytics tests. [Run 25](https://github.com/s70525261-lgtm/smartbank/actions/runs/48012827079) passed backend and frontend CI again, including the regional account-to-account held transfer with separate officer review and matching debit/credit balances.
