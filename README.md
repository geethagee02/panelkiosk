# PanelKiosk

A shop-floor machine panel for an Android tablet. The operator sees the machine state, any active alarm, and a short event log. The log is stored on the tablet first (Room), then sent to a small Node API when the API is reachable. A tiny React page shows what the API has received.

This is a personal portfolio sample by Geetha M. The machine, its CAN traffic, and its alarms are simulated.

```
panelkiosk/
├── app/            Android app (Kotlin, Jetpack Compose, one XML layout)
├── api/            Node + node:sqlite REST API on port 8794
└── status-page/    React + JavaScript status page (Vite)
```

## How the app works

1. `CanBusSimulator` pretends to be a machine controller. Every 250 ms it emits candump-style text lines such as `100#01046A2A`.
2. `CanFrameParser` parses each line into a `CanFrame`, and `MachineSignalDecoder` turns frames into signals: status, part counter, alarm.
3. `MachineRepository` folds the signals into a `MachineSnapshot` and exposes it as a `StateFlow`.
4. `PanelViewModel` combines that snapshot with the Room event log and sync status into one `PanelUiState`. The Compose screen collects it, so the UI updates live.
5. Operator actions (start, stop, maintenance, reset alarm, raise alarm, add note) and machine alarms become `PanelEvent`s. `EventRepository` validates each one, writes it to Room, and asks WorkManager to sync.
6. `SyncWorker` sends due events with `POST /events`. If the API is down, the event stays in Room and the worker retries with backoff.

## Where each piece of the stack is used

| Stack item | Where |
|---|---|
| Kotlin, Android SDK | `app/` (minSdk 26, target/compile 35) |
| Jetpack Compose | `ui/PanelScreen.kt`, the HMI operator screen |
| Small XML layout | `res/layout/view_sync_banner.xml`, inflated inside Compose with `AndroidView` (API online/offline, queued count) |
| MVVM | `PanelViewModel` exposes a single `StateFlow<PanelUiState>`. Repositories sit below it, and manual DI lives in `AppContainer`. |
| Coroutines and Flow | Simulator `flow {}`, `runningFold` and `stateIn` for the machine, `combine` in the ViewModel, Room `Flow` queries |
| Room | `data/local/` stores the `events` table. It is the source of truth for the log. |
| WorkManager | `sync/SyncWorker.kt`: one-time sync per new event (network constraint, exponential backoff), plus a 15-minute periodic safety net |
| Offline-first | The UI only reads Room. Sync rules live in `domain/OfflineQueue.kt` (`OfflineQueueRules`). |
| Retrofit REST | `data/remote/PanelApi.kt`: `POST /events`, `GET /status` |
| HMI-style screen | Large state tile with colour per state, RPM, temperature and part count, an alarm banner with RESET, 72 dp touch buttons, and a terminal-style log |
| Real-time UI | The machine snapshot updates 4×/s, and Room re-emits the log and pending count on every insert or sync |
| CAN-style parser | `domain/CanFrame.kt`, `domain/MachineSignals.kt` (see below) |
| Kiosk / lock task | `kiosk/Kiosk.kt`, `PanelDeviceAdminReceiver`, `android:lockTaskMode="if_whitelisted"` (see below) |
| React.js + JavaScript | `status-page/`, which polls `GET /status` and `GET /events` every 3 s |
| Node + node:sqlite | `api/`, with no npm dependencies |

### Offline queue rules (`OfflineQueueRules`)

- Validation: an alarm with an empty message is rejected. Every message must be non-empty and at most 280 characters. Severity is 0..3, and an alarm needs 1..3.
- Due: not synced, not permanently failed, fewer than 8 attempts, and past its backoff. Backoff is 10 s, 20 s, 40 s and so on, capped at 15 min.
- Batch: alarms go first, then the oldest events, at most 25 per run.
- Result mapping: 2xx means synced. 409 counts as a duplicate, so it is also synced. No response, 408, 429 or 5xx is retried. Any other 4xx is marked failed and not retried.
- Each event has a `clientId` (UUID). The API ignores a repeat of the same `clientId`, so a retry after a lost response does not create a duplicate.

### CAN-style frame parser: a basics simulator

This is a learning sample of the classic CAN 2.0 frame format: an 11-bit or 29-bit id and 0–8 data bytes, written as `candump`/`cansend` text. **It does not connect to CAN hardware, a vehicle, or a real machine controller.** The frame map is invented for this sample:

| id | meaning | bytes |
|---|---|---|
| `0x100` | status | b0 state (0 idle, 1 running, 2 alarm, 3 maintenance), b1–2 spindle rpm, b3 temperature °C |
| `0x101` | part counter | b0–3 uint32, big-endian |
| `0x1A0` | alarm | b0–1 code (0 = cleared), b2 severity |

The parser rejects missing `#`, wrong id lengths, ids out of range, non-hex input, odd digit counts, more than 8 bytes, and remote frames. The simulator sends a corrupt line now and then, and the screen shows the `frames ok / bad` count.

### Kiosk mode and an MDM note

- **Without an MDM or device owner (a normal install):** tapping **ENTER KIOSK** calls `startLockTask()`. Android treats that as *screen pinning*: the user sees a confirmation and can leave by holding Back + Overview. This deters casual exits but is not a lockdown.
- **As device owner on a test device:** on a freshly reset device or emulator with no accounts, run
  ```
  adb shell dpm set-device-owner io.github.geethagee02.panelkiosk/.kiosk.PanelDeviceAdminReceiver
  ```
  The app then allow-lists itself with `setLockTaskPackages`, and it enters full lock task mode on launch with no prompt. Home and Recents are hidden. Long-press the kiosk button to exit. To undo, run `adb shell dpm remove-active-admin io.github.geethagee02.panelkiosk/.kiosk.PanelDeviceAdminReceiver`. That only works for a test-only build, such as one installed from Android Studio's Run button. Otherwise, factory reset the device.
- **In a real deployment**, an MDM/EMM (for example Android Enterprise with a dedicated-device policy) would provision the tablet, set the lock task allow-list, push app updates, and control system UI. This sample does not include or claim any MDM integration. It only shows the app-side hooks that such a policy uses.

## Run it

### 1. API (Node 22.13 or newer)

```
cd api
npm start          # http://0.0.0.0:8794, data in api/panelkiosk.db
npm test           # node --test
```

| Method | Path | Notes |
|---|---|---|
| `POST` | `/events` | JSON `{clientId, machineId, type: "alarm"/"state"/"note", message, severity 0..3, createdAt}`. Returns 201 when created, 200 for a repeat `clientId`, and 400 when invalid (including an empty alarm). |
| `GET` | `/events?limit=50&machineId=CNC-01` | Newest first. `limit` is 1..500. |
| `GET` | `/status` | `{ok, events, machines, openAlarms, lastEventAt, machineStates, serverTime}` |

### 2. Android app

Open the repository root in Android Studio and run the `app` configuration on a tablet emulator in landscape. The emulator reaches your PC's API at `http://10.0.2.2:8794/`. For a real tablet on the same Wi-Fi:

```
./gradlew installDebug -PpanelApiUrl=http://<your-pc-ip>:8794/
```

Also add that IP to `app/src/main/res/xml/network_security_config.xml`, because cleartext HTTP is allowed only for the hosts listed there.

To try offline-first, stop the API, raise a few alarms (the banner shows them queued), then start the API again. The queued events sync and their log rows change from `…` to `✓`.

Unit tests (parser and offline queue rules): `./gradlew test`

### 3. Status page

```
cd status-page
npm install
npm run dev        # http://localhost:5174
```

Set `VITE_API_URL` if the API is not on `http://localhost:8794`.

## Tests

- `app/src/test/.../CanFrameParserTest.kt`: parsing, error cases, signal decoding, snapshot updates
- `app/src/test/.../OfflineQueueRulesTest.kt`: validation (empty alarm), backoff, due rules, batch order, HTTP outcome mapping
- `api/test/api.test.js`: POST/GET/status, empty-alarm rejection, idempotent retries, limits, errors

## Author

Geetha M · [github.com/geethagee02](https://github.com/geethagee02)
