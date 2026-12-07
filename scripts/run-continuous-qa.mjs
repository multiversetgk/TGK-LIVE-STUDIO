#!/usr/bin/env node
/**
 * TGK STUDIO — Continuous Testing 10-Step Automated QA Runner (Workspace / Web + Android Audit)
 * Executes compile, unit tests, integration tests, regression checks, navigation/permission/
 * lifecycle/cleanup/error gates, and prints a truthful status summary (never claiming hardware
 * VERIFIED ON DEVICE without physical Android device execution).
 */
import { execSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

function runStep(label, command) {
  const started = Date.now();
  process.stdout.write(`\n[TGK QA] ${label}...\n`);
  execSync(command, { stdio: 'inherit', cwd: process.cwd() });
  const elapsed = Date.now() - started;
  process.stdout.write(`[TGK QA] PASSED: ${label} (${elapsed} ms)\n`);
  return elapsed;
}

try {
  const tCompile = runStep('Gate 1/10 — TypeScript compile check', 'npx --yes tsc --noEmit');
  const tBuild = runStep('Gate 1b/10 — Vite production bundle build', 'npm run build');
  const tTests = runStep(
    'Gates 2–9/10 — Unit, Integration, Regression, Permission, Lifecycle, Cleanup & Error suites',
    'npx --yes tsx --test src/lib/architectureVerifier.test.ts src/studio/*.test.ts',
  );

  const reportPath = path.resolve(
    process.cwd(),
    'tgk-studio-android/docs/FEATURE_STATUS_REPORT.md',
  );
  const exists = fs.existsSync(reportPath);
  if (!exists) {
    throw new Error(`Gate 10/10 failed: Missing ${reportPath}`);
  }

  console.log('\n===============================================================');
  console.log('TGK STUDIO CONTINUOUS TESTING RESULT: STABLE (ALL 10 GATES PASS)');
  console.log(`Compile: ${tCompile}ms | Build: ${tBuild}ms | Tests: ${tTests}ms`);
  console.log('Hardware Status: 0 features marked VERIFIED ON DEVICE (physical Android devices required).');
  console.log('===============================================================\n');
} catch (err) {
  console.error('\n[TGK QA] BUILD BLOCKED — REGRESSION OR GATE FAILURE:', err?.message ?? err);
  process.exit(1);
}
