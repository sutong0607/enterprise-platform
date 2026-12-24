#!/usr/bin/env node
/**
 * Stage 13 backend coverage gate.
 *
 * Reads the JaCoCo aggregate CSV produced by `mvn -B -ntp verify`
 * (backend/admin-api/target/site/jacoco-aggregate/jacoco.csv) and enforces a 70% line
 * coverage floor for the core modules: common, iam, permission, workflow, form, crm, billing.
 * `module-permission` is a reserved module with no production classes yet and is reported N/A.
 *
 * Usage: node scripts/check-backend-coverage.mjs [--json <outPath>]
 */
import fs from 'node:fs'
import path from 'node:path'

const args = process.argv.slice(2)
let jsonOut = process.env.COVERAGE_JSON ?? 'docs/evidence/stage13/backend-coverage.json'
const jsonIdx = args.indexOf('--json')
if (jsonIdx >= 0) jsonOut = args[jsonIdx + 1]
const csvPath =
  process.env.JACOCO_CSV ?? 'backend/admin-api/target/site/jacoco-aggregate/jacoco.csv'
const THRESHOLD = Number(process.env.CORE_COVERAGE_THRESHOLD ?? 70)
const CORE = ['common', 'iam', 'permission', 'workflow', 'form', 'crm', 'billing']

if (!fs.existsSync(csvPath)) {
  console.error(`JaCoCo aggregate CSV not found: ${csvPath}`)
  console.error('Run: cd backend && mvn -B -ntp verify')
  process.exit(2)
}

const lines = fs.readFileSync(csvPath, 'utf8').trim().split(/\r?\n/)
const header = lines.shift().split(',')
const idx = (name) => header.indexOf(name)
const acc = new Map(CORE.map((name) => [name, { linesCovered: 0, linesTotal: 0, branchesCovered: 0, branchesTotal: 0 }]))
for (const line of lines) {
  if (!line) continue
  const cols = line.split(',')
  const pkg = cols[idx('PACKAGE')]
  const module = pkg.split('.')[3]
  if (!acc.has(module)) continue
  const item = acc.get(module)
  item.linesCovered += Number(cols[idx('LINE_COVERED')])
  item.linesTotal += Number(cols[idx('LINE_COVERED')]) + Number(cols[idx('LINE_MISSED')])
  item.branchesCovered += Number(cols[idx('BRANCH_COVERED')])
  item.branchesTotal += Number(cols[idx('BRANCH_COVERED')]) + Number(cols[idx('BRANCH_MISSED')])
}

const report = {
  stage: 'stage-13',
  generatedAt: new Date().toISOString(),
  metric: 'line coverage of com.enterprise.platform.<core module> (JaCoCo aggregate)',
  thresholdPercent: THRESHOLD,
  modules: [],
  allPassed: true,
}
let failed = false
for (const name of CORE) {
  const item = acc.get(name)
  if (item.linesTotal === 0) {
    report.modules.push({ module: name, status: 'n/a', note: 'no production classes (reserved empty module)' })
    console.log(`${name.padEnd(10)} n/a (no production classes)`)
    continue
  }
  const linePct = (item.linesCovered / item.linesTotal) * 100
  const branchPct =
    item.branchesTotal === 0 ? null : (item.branchesCovered / item.branchesTotal) * 100
  const passed = linePct >= THRESHOLD
  if (!passed) failed = true
  report.modules.push({
    module: name,
    status: passed ? 'passed' : 'failed',
    linesCovered: item.linesCovered,
    linesTotal: item.linesTotal,
    lineCoveragePercent: Number(linePct.toFixed(2)),
    branchCoveragePercent: branchPct === null ? null : Number(branchPct.toFixed(2)),
  })
  console.log(
    `${name.padEnd(10)} lines ${String(item.linesCovered).padStart(5)}/${String(item.linesTotal).padEnd(5)} ` +
      `${linePct.toFixed(1).padStart(5)}%  branch ${branchPct === null ? 'n/a' : branchPct.toFixed(1) + '%'}  ${passed ? 'PASS' : 'FAIL'}`,
  )
}
report.allPassed = !failed
if (jsonOut) {
  fs.mkdirSync(path.dirname(jsonOut), { recursive: true })
  fs.writeFileSync(jsonOut, JSON.stringify(report, null, 2) + '\n')
  console.log(`report: ${jsonOut}`)
}
if (failed) {
  console.error(`Core module line coverage is below ${THRESHOLD}%`)
  process.exit(1)
}
