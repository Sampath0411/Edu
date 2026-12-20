#!/usr/bin/env node
// Generates the latest.json manifest published with every Android GitHub Release.
//
// Usage:
//   node scripts/release/generate-latest-json.mjs \
//     --version-name 1.1.0 --version-code 2 \
//     --apk android/app/build/outputs/apk/release/app-release.apk \
//     --notes-file release-notes.md \
//     --output latest.json
//
// Only Node built-ins are used so it runs on any CI runner without `npm ci`.
import { createHash } from 'node:crypto'
import { existsSync, readFileSync, statSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const REPO_ROOT = resolve(HERE, '..', '..')
export const DEFAULT_REPO = 'Sampath0411/Edu'
export const DEFAULT_NOTES = 'Bug fixes and improvements.'

export function parseArgs(argv) {
  const positional = []
  const flags = new Map()
  const valued = new Set([
    'version-name',
    'version-code',
    'apk',
    'repo',
    'output',
    'notes',
    'notes-file',
    'published-at',
    'tag',
  ])
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i]
    if (!arg.startsWith('--')) {
      positional.push(arg)
      continue
    }
    const eq = arg.indexOf('=')
    if (eq !== -1) {
      flags.set(arg.slice(2, eq), arg.slice(eq + 1))
      continue
    }
    const key = arg.slice(2)
    if (valued.has(key)) {
      const next = argv[i + 1]
      if (next === undefined) throw new Error(`missing value for --${key}`)
      flags.set(key, next)
      i += 1
    } else {
      flags.set(key, true)
    }
  }
  return { positional, flags }
}

function readGradleVersion() {
  const text = readFileSync(resolve(REPO_ROOT, 'android/app/build.gradle.kts'), 'utf8')
  const name = text.match(/^\s*versionName\s*=\s*"([^"]+)"/m)
  const code = text.match(/^\s*versionCode\s*=\s*(\d+)/m)
  if (!name || !code) throw new Error('could not read versionName/versionCode from android/app/build.gradle.kts')
  return { versionName: name[1], versionCode: Number.parseInt(code[1], 10) }
}

export function buildLatestJson({
  versionName,
  versionCode,
  apkPath,
  repo = DEFAULT_REPO,
  notes = DEFAULT_NOTES,
  publishedAt = new Date().toISOString(),
  tag = `android-v${versionName}`,
}) {
  const apk = resolve(apkPath)
  if (!existsSync(apk)) throw new Error(`APK not found: ${apk}`)
  const stat = statSync(apk)
  if (!stat.isFile() || stat.size <= 0) throw new Error(`APK is empty or not a file: ${apk}`)
  const sha256 = createHash('sha256').update(readFileSync(apk)).digest('hex')
  const cleanNotes = String(notes || '').replace(/\r\n/g, '\n').trim() || DEFAULT_NOTES
  return {
    versionCode: Number(versionCode),
    versionName: String(versionName),
    apkUrl: `https://github.com/${repo}/releases/download/${tag}/app-release.apk`,
    sha256,
    sizeBytes: stat.size,
    notes: cleanNotes,
    publishedAt,
  }
}

const invokedDirectly = process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)
if (invokedDirectly) {
  try {
    const { flags } = parseArgs(process.argv.slice(2))
    const gradle = readGradleVersion()
    const versionName = flags.get('version-name') || gradle.versionName
    const versionCode = Number(flags.get('version-code') || gradle.versionCode)
    if (!Number.isSafeInteger(versionCode) || versionCode <= 0) throw new Error(`invalid versionCode: ${flags.get('version-code')}`)
    if (!versionName) throw new Error('missing versionName')
    const apkPath = flags.get('apk') || 'android/app/build/outputs/apk/release/app-release.apk'
    const repo = flags.get('repo') || DEFAULT_REPO
    const output = resolve(flags.get('output') || 'latest.json')
    let notes = flags.get('notes') || ''
    const notesFile = flags.get('notes-file')
    if (notesFile) {
      const notesPath = resolve(notesFile)
      if (existsSync(notesPath)) notes = readFileSync(notesPath, 'utf8')
    }
    const publishedAt = flags.get('published-at') || new Date().toISOString()
    const tag = flags.get('tag') || `android-v${versionName}`
    const payload = buildLatestJson({ versionName, versionCode, apkPath, repo, notes, publishedAt, tag })
    writeFileSync(output, `${JSON.stringify(payload, null, 2)}\n`, 'utf8')
    console.log(`Wrote ${output}`)
    console.log(`versionName=${payload.versionName} versionCode=${payload.versionCode}`)
    console.log(`sha256=${payload.sha256}`)
    console.log(`sizeBytes=${payload.sizeBytes}`)
    console.log(`apkUrl=${payload.apkUrl}`)
  } catch (error) {
    console.error(`error: ${error.message}`)
    process.exit(1)
  }
}
