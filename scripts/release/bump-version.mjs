#!/usr/bin/env node
// Bumps the app version in android/app/build.gradle.kts (the single source of truth).
//
// Usage:
//   node scripts/release/bump-version.mjs <versionName> <versionCode> [--force]
// Example:
//   node scripts/release/bump-version.mjs 1.1.0 2
//
// versionCode must increase for every published release: Android only installs an
// update when the new APK's versionCode is greater than the installed one.
import { readFileSync, writeFileSync } from 'node:fs'
import { GRADLE_FILE, readVersionFromGradle } from './read-version.mjs'

const VERSION_NAME_RE = /^\d+\.\d+\.\d+(?:[-+][0-9A-Za-z.-]+)?$/

function fail(message) {
  console.error(`error: ${message}`)
  console.error('usage: node scripts/release/bump-version.mjs <versionName> <versionCode> [--force]')
  process.exit(1)
}

const argv = process.argv.slice(2)
const positional = argv.filter((arg) => !arg.startsWith('--'))
const flags = new Set(argv.filter((arg) => arg.startsWith('--')).map((arg) => arg.slice(2)))
const [versionName, versionCodeArg] = positional
if (!versionName || !versionCodeArg) fail('missing <versionName> and/or <versionCode>')
if (positional.length > 2) fail(`unexpected extra arguments: ${positional.slice(2).join(' ')}`)
if (!VERSION_NAME_RE.test(versionName)) {
  fail(`invalid versionName "${versionName}" (expected something like 1.1.0 or 1.1.0-beta.1)`)
}
if (!/^\d+$/.test(versionCodeArg)) fail(`invalid versionCode "${versionCodeArg}" (expected a positive integer)`)
const versionCode = Number.parseInt(versionCodeArg, 10)
if (!Number.isSafeInteger(versionCode) || versionCode <= 0) fail('versionCode must be a positive integer')

const original = readFileSync(GRADLE_FILE, 'utf8')
const current = readVersionFromGradle(original)
const force = flags.has('force')

if (versionCode === current.versionCode && versionName === current.versionName) {
  fail(`already at ${current.versionName} (versionCode ${current.versionCode}); nothing to bump`)
}
if (!force && versionCode <= current.versionCode) {
  fail(
    `versionCode must increase: current is ${current.versionCode}, got ${versionCode}. ` +
      'Android will not install an update with the same or lower versionCode. Pass --force to override.',
  )
}

const namePattern = /^(\s*versionName\s*=\s*)"[^"]*"/m
const codePattern = /^(\s*versionCode\s*=\s*)\d+/m
if (!namePattern.test(original) || !codePattern.test(original)) {
  fail('could not locate versionName/versionCode lines in android/app/build.gradle.kts')
}

const updated = original
  .replace(namePattern, `$1"${versionName}"`)
  .replace(codePattern, `$1${versionCode}`)

const check = readVersionFromGradle(updated)
if (check.versionName !== versionName || check.versionCode !== versionCode) {
  fail('version bump failed to verify; android/app/build.gradle.kts was not modified')
}

writeFileSync(GRADLE_FILE, updated)
console.log(
  `Bumped ${current.versionName} (${current.versionCode}) -> ${check.versionName} (${check.versionCode}) in android/app/build.gradle.kts`,
)
console.log('Next: commit the change and push to main (or run the Android release workflow manually).')
