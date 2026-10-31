const { defineConfig } = require('@playwright/test');
module.exports = defineConfig({
  testDir: './tests', timeout: 90000, expect: {timeout: 12000},
  fullyParallel: false, workers: 1, retries: 0,
  reporter: [['list'], ['html', {outputFolder:'playwright-report',open:'never'}], ['json',{outputFile:'test-results/results.json'}]],
  use: {baseURL: process.env.SACO_URL || 'http://localhost:3000', trace:'retain-on-failure', screenshot:'only-on-failure', video:'retain-on-failure'},
  projects: [{name:'chromium',use:{browserName:'chromium'}}]
});
