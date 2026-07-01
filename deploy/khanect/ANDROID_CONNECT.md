# Connect Android app to Khanect VPS Hermes

## Your infrastructure

| Item | Value |
|------|--------|
| VPS IP | `194.164.149.3` |
| Domain | `khanect.com` |
| Gateway URL | `https://awwal.khanect.com` |
| Hermes bridge | `https://awwal.khanect.com/agents/hermes` |

DNS `awwal.khanect.com` → `194.164.149.3` (added via Hostinger MCP).

## 1. Finish VPS bootstrap (requires SSH)

```bash
SKIP_DNS=1 DEPLOY_HOST=root@194.164.149.3 ./scripts/bootstrap-khanect-vps.sh
```

After bootstrap, on the VPS:

```bash
sudo nano /etc/awwal/gateway.env
# Set HERMES_UPSTREAM_KEY to your Hermes API key on :8642
sudo systemctl restart awwal-gateway
```

Ensure Hermes is running on loopback:

```bash
curl -s http://127.0.0.1:8642/
```

## 2. Verify gateway

Mobile and setup APIs use `GATEWAY_API_KEY` (stored on the phone). Bridge keys stay server-side.

```bash
curl -s https://awwal.khanect.com/
curl -s -H "Authorization: Bearer YOUR_GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```

Optional server-side bridge check (VPS only, not on phone):

```bash
curl -s -H "Authorization: Bearer YOUR_HERMES_BRIDGE_KEY" \
  https://awwal.khanect.com/agents/hermes/manifest
```

Read secrets from VPS:

```bash
ssh root@194.164.149.3 'sudo grep -E "^(GATEWAY_API_KEY|HERMES_BRIDGE_KEY)=" /etc/awwal/gateway.env'
```

## 3. Build Android staging APK

```bash
cd android-client-shell
./gradlew assembleStagingDebug \
  -Pawwal.gateway.url=https://awwal.khanect.com \
  -Pawwal.gateway.apiKey=YOUR_GATEWAY_API_KEY
```

## 4. Phone setup (friendly path)

1. On VPS, open **`https://awwal.khanect.com/setup`** and generate a 15-minute QR code (requires `GATEWAY_API_KEY`).
2. In the Android app, complete the **setup wizard** (paste link or scan QR).
3. Tap **Add Hermes** in the wizard or **Agents → Add Hermes**.
4. Send `hi` to confirm streaming.

### Manual fallback

1. **Settings** → Server address `https://awwal.khanect.com` + **Access key** (`GATEWAY_API_KEY`) → Save
2. **Agents** → **Add Hermes** (no bridge key needed on the phone)
3. Open **Hermes** chat and send a test message.