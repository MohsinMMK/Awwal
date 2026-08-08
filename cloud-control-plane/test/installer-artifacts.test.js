import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const installerPath = fileURLToPath(new URL('../public/install.sh', import.meta.url));
const cliPath = fileURLToPath(new URL('../public/awwal-cli', import.meta.url));

const loadArtifacts = async () => {
  const [installer, cli] = await Promise.all([
    readFile(installerPath, 'utf8'),
    readFile(cliPath, 'utf8')
  ]);
  return { installer, cli };
};

test('bundled installer pins one supervised Hermes runtime with private native RPC', async () => {
  const { installer } = await loadArtifacts();
  assert.match(
    installer,
    /^HERMES_IMAGE=nousresearch\/hermes-agent@sha256:16788311e2fa3035456bdc1bafb8ec2b1777db64ebf020af9bb7eb73c3712c9e$/m
  );
  assert.match(installer, /HERMES_RPC_TOKEN=\$\(openssl rand -hex 32\)/);
  assert.match(installer, /HERMES_DASHBOARD_SESSION_TOKEN=\$HERMES_RPC_TOKEN/);
  assert.match(installer, /HERMES_RPC_URL=ws:\/\/127\.0\.0\.1:9119\/api\/ws/);
  assert.match(installer, /HERMES_DASHBOARD: "1"/);
  assert.match(installer, /HERMES_DASHBOARD_HOST: 127\.0\.0\.1/);
  assert.match(installer, /HERMES_DASHBOARD_PORT: "9119"/);
  assert.match(
    installer,
    /^NETNS_IMAGE=alpine@sha256:4bcff63911fcb4448bd4fdacec207030997caf25e9bea4045fa6c8c44de311d1$/m
  );
  assert.match(installer, /network_mode: "service:netns"/);
  assert.doesNotMatch(installer, /^\s+network_mode: "service:gateway"$/m);
  assert.match(installer, /reverse_proxy netns:3000/);
  assert.equal(
    installer.match(/volumes: \["\/srv\/awwal\/data\/hermes:\/opt\/data"\]/g)?.length,
    1
  );
  assert.match(installer, /shm_size: 1g/);
  assert.match(installer, /tool_loop_guardrails\.hard_stop_enabled true/);

  const hermesService = installer.slice(
    installer.indexOf('  hermes:'),
    installer.indexOf('\nYAML\nfi', installer.indexOf('  hermes:'))
  );
  assert.ok(hermesService.length > 0);
  assert.match(hermesService, /\/etc\/awwal\/hermes\.env/);
  assert.match(hermesService, /\/etc\/awwal\/hermes-rpc\.env/);
  assert.match(hermesService, /network_mode: "service:netns"/);
  assert.doesNotMatch(hermesService, /^\s+ports:/m);
  assert.doesNotMatch(installer, /^  hermes-rpc:/m);
});

test('resume reuses verified CLI bytes and migrates legacy shared networking with a backup', async () => {
  const { installer } = await loadArtifacts();
  assert.match(installer, /trusted_cli="\/usr\/local\/libexec\/awwal-cli-\$CLI_SHA256"/);
  assert.match(installer, /if \[\[ -f "\$trusted_cli" \]\]/);
  assert.match(installer, /migrate_legacy_gateway_network_namespace/);
  assert.match(installer, /netns-migration-\$\(date -u \+%Y%m%dT%H%M%SZ\)/);
  assert.match(installer, /docker compose[\s\S]*-f "\$compose_candidate" config --quiet/);
});

test('existing-Hermes mode requires authenticated native RPC configuration', async () => {
  const { installer } = await loadArtifacts();
  assert.doesNotMatch(installer, /Container-reachable Hermes URL/);
  assert.doesNotMatch(installer, /Hermes API key/);
  assert.match(installer, /Container-reachable Hermes RPC WebSocket URL/);
  assert.match(installer, /Hermes dashboard session token/);
  assert.match(installer, /\^wss\?:\/\/\[\^\[:space:\]\]\+\/api\/ws\$/);
  assert.match(installer, /Hermes RPC did not become ready/);
  assert.match(installer, /"X-Hermes-Session-Token": token/);
});

test('operator tooling covers RPC doctor, logs, recovery, and backup ordering', async () => {
  const { cli } = await loadArtifacts();
  assert.match(cli, /rpc_probe \|\| \{ echo "Hermes RPC authenticated probe failed"/);
  assert.match(cli, /gateway_rpc_token.*dashboard_rpc_token/s);
  assert.match(cli, /gateway\|hermes\|caddy/);
  assert.match(cli, /for service in gateway hermes/);
  assert.match(cli, /if ! compose pull gateway \|\| ! compose up -d --remove-orphans \|\| ! wait_ready 120/);
  assert.match(cli, /compose up -d --remove-orphans\n    wait_ready 120\n    echo "Rollback complete\."/);
});

test('installer pins the exact published CLI bytes', async () => {
  const { installer } = await loadArtifacts();
  const cli = await readFile(cliPath);
  const expected = /^CLI_SHA256=([a-f0-9]{64})$/m.exec(installer)?.[1];
  assert.ok(expected, 'installer must declare CLI_SHA256');
  assert.equal(createHash('sha256').update(cli).digest('hex'), expected);
});
