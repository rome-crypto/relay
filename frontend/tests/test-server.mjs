import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const port = process.env.RELAY_E2E_PORT;
const origin = `http://127.0.0.1:${port}`;
const data = mkdtempSync(join(tmpdir(), 'relay-'));
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', 'java') : 'java';
writeFileSync(join(data, 'setup-token'), 'relay-browser-test-setup-token-only', { mode: 0o600 });
const repo = join(data, 'Demo');
mkdirSync(repo);
function git(...args) {
  const result = spawnSync('git', ['-C', repo, ...args], { encoding: 'utf8' });
  if (result.status !== 0) throw new Error(result.stderr || String(result.error));
}
git('init', '-b', 'main');
writeFileSync(join(repo, 'app.txt'), 'Build: development\n');
git('add', 'app.txt');
git('-c', 'user.name=Relay tests', '-c', 'user.email=tests@relay.invalid', 'commit', '-m', 'Initial');
writeFileSync(join(repo, 'app.txt'), 'Build: preview\n');

const app = spawn(java, ['--enable-native-access=ALL-UNNAMED', '-jar', '../build/libs/relay.jar',
  `--server.port=${port}`], {
  stdio: 'inherit',
  env: {
    ...process.env,
    RELAY_ORIGIN: origin,
    RELAY_DATA_DIR: data,
    RELAY_PROJECT_ROOT: data,
    RELAY_ALLOW_INSECURE_LOOPBACK: 'true',
    RELAY_SECURE_COOKIE: 'false',
  },
});

function cleanState() {
  spawnSync(process.env.RELAY_TMUX ?? 'tmux', ['-S', join(data, 'tmux.sock'), 'kill-server'], { timeout: 5_000 });
  rmSync(data, { recursive: true, force: true });
}

for (const signal of ['SIGINT', 'SIGTERM']) process.on(signal, () => app.kill(signal));
app.once('error', error => { console.error(error.message); cleanState(); process.exitCode = 1; });
app.once('exit', code => { cleanState(); process.exitCode = code ?? 0; });
