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

test('bundled installer pins Hermes and keeps Gateway plus native RPC on a stable netns anchor', async () => {
  const { installer } = await loadArtifacts();
  assert.match(
    installer,
    /^HERMES_IMAGE=nousresearch\/hermes-agent@sha256:9c841866021c54c4596849f6135717e8a4d52ba510b7f52c50aef1de1a283973$/m
  );
  assert.match(installer, /HERMES_RPC_TOKEN=\$\(openssl rand -hex 32\)/);
  assert.match(installer, /HERMES_DASHBOARD_SESSION_TOKEN=\$HERMES_RPC_TOKEN/);
  assert.match(installer, /HERMES_RPC_URL=ws:\/\/127\.0\.0\.1:9119\/api\/ws/);
  assert.match(installer, /command: \["serve", "--host", "127\.0\.0\.1", "--port", "9119"\]/);
  assert.match(
    installer,
    /^NETNS_IMAGE=alpine@sha256:4bcff63911fcb4448bd4fdacec207030997caf25e9bea4045fa6c8c44de311d1$/m
  );
  assert.match(installer, /network_mode: "service:netns"/);
  assert.doesNotMatch(installer, /^\s+network_mode: "service:gateway"$/m);
  assert.match(installer, /reverse_proxy netns:3000/);
  assert.match(installer, /volumes: \["\/srv\/awwal\/data\/hermes:\/opt\/data"\]/);

  const rpcService = installer.slice(
    installer.indexOf('  hermes-rpc:'),
    installer.indexOf('\nYAML\nfi', installer.indexOf('  hermes-rpc:'))
  );
  assert.ok(rpcService.length > 0);
  assert.doesNotMatch(rpcService, /^\s+ports:/m);
  assert.doesNotMatch(installer, /gateway:[\s\S]*depends_on:[^\n]*hermes-rpc/);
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
  assert.match(cli, /gateway\|hermes\|hermes-rpc\|caddy/);
  assert.match(cli, /for service in hermes-rpc gateway hermes/);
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
