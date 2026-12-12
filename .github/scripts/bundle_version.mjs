import { execFileSync } from 'node:child_process'
import { appendFileSync, mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import semanticRelease from 'semantic-release'

const channel = process.env.GITHUB_REF_NAME === 'main' ? 'main' : 'dev'
const config = JSON.parse(readFileSync('.releaserc', 'utf8'))
const analyzer = config.plugins.find(plugin => plugin[0] === '@semantic-release/commit-analyzer')
if (!analyzer) throw new Error('Missing release commit analyzer')

const workspace = process.cwd()
const checkout = mkdtempSync(join(tmpdir(), 'bundle-version-'))
const git = (...args) => execFileSync('git', ['-C', checkout, ...args], { stdio: 'inherit' })
try {
  git('clone', '--quiet', '--shared', '--no-checkout', workspace, '.')
  git('switch', '--quiet', '--detach', process.env.GITHUB_SHA)
  git('fetch', '--quiet', '--no-tags', workspace, '+refs/remotes/origin/main:refs/heads/main',
    '+refs/notes/*:refs/notes/*')
  // Personal forks may not carry the upstream dev branch. Keep the dry-run build
  // usable by evaluating the fork's main history on both configured channels.
  try {
    git('show-ref', '--verify', '--quiet', 'refs/heads/dev')
  } catch {
    git('branch', 'dev', 'main')
  }
  git('switch', '--quiet', '-C', channel)
  const release = await semanticRelease({
    branches: config.branches,
    repositoryUrl: pathToFileURL(join(checkout, '.git')).href,
    dryRun: true,
    ci: false,
    plugins: [analyzer],
  }, { cwd: checkout, env: { PATH: process.env.PATH, HOME: process.env.HOME } })
  const currentMatch = /^version\s*=\s*(\S+)$/m.exec(readFileSync('gradle.properties', 'utf8'))
  if (!currentMatch) throw new Error('Could not read version from gradle.properties')
  const current = currentMatch[1]
  appendFileSync(process.env.GITHUB_OUTPUT, `version=${release?.nextRelease?.version ?? current}\n`)
} finally {
  rmSync(checkout, { recursive: true, force: true })
}
