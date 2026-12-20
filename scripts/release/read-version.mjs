#!/usr/bin/env node
// Reads the single source of truth for the Android app version:
// versionCode / versionName in android/app/build.gradle.kts.
//
// Usage:
//   node scripts/release/read-version.mjs                 -> "1.0.0 1"
//   node scripts/release/read-version.mjs --json          -> {"versionName":"1.0.0","versionCode":1}
//   node scripts/release/read-version.mjs --github-output -> key=value lines for $GITHUB_OUTPUT
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
export const REPO_ROOT = resolve(HERE, '..', '..')
export const GRADLE_FILE = resolve(REPO_ROOT, 'android', 'app', 'build.gradle.kts')

export function readVersionFromGradle(text) {
  const nameMatch = text.match(/^\s*versionName\s*=\s*"([^"]+)"/m)
  const codeMatch = text.match(/^\s*versionCode\s*=\s*(\d+)/m)
  if (!nameMatch || !codeMatch) {
    throw new Error(
      'Could not find versionName = "..." and versionCode = <n> in android/app/build.gradle.kts',
    )
  }
  const versionCode = Number.parseInt(codeMatch[1], 10)
  if (!Number.isSafeInteger(versionCode) || versionCode <= 0) {
    throw new Error(`Invalid versionCode in android/app/build.gradle.kts: ${codeMatch[1]}`)
  }
  return { versionName: nameMatch[1], versionCode }
}

export function readVersion() {
  return readVersionFromGradle(readFileSync(GRADLE_FILE, 'utf8'))
}

const invokedDirectly = process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)
if (invokedDirectly) {
  try {
    const version = readVersion()
    if (process.argv.includes('--github-output')) {
      console.log(`version_name=${version.versionName}`)
      console.log(`version_code=${version.versionCode}`)
      console.log(`tag=android-v${version.versionName}`)
    } else if (process.argv.includes('--json')) {
      console.log(JSON.stringify(version))
    } else {
      console.log(`${version.versionName} ${version.versionCode}`)
    }
  } catch (error) {
    console.error(`error: ${error.message}`)
    process.exit(1)
  }
}
