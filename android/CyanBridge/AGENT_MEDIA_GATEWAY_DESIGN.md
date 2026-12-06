# Agent Media Gateway: giving your own phone agents glasses photos and live video

Status: design only, nothing implemented. Written Dec 6, 2026 against `main` at `b655f5d`.

## 1. How the agent integration works today

There are two separate "agent" paths in CyanBridge, and neither one hands media to an agent you run yourself.

**Local Agent (phone control).** CyanBridge runs its own agent loop in `localagent/TaskerLocalAgentService.kt`. The "brain" is whatever model CyanBridge is set to (`AgentInferenceRouter`: an on-device model or a remote OpenAI-compatible endpoint). The "hands and eyes" are Tasker plus AutoInput: every step is a broadcast to Tasker (`TaskerAgentBridge`, `TaskerAgentContract`) asking it to dump the screen or tap/type, and Tasker broadcasts the result back.

**Phone-assistant image handoff.** When the glasses' AI button takes a photo and the route is the phone assistant, `ai/questions/ExternalAssistantHandoff.kt` shares the JPEG to Gemini or ChatGPT with `ACTION_SEND`, then broadcasts `AI_EVENT` to Tasker so an imported profile (`gemini-v3`, `chatgpt-v1`) can drive those apps' UI with AutoInput. When the share fails or the phone is locked, AutoInput does the whole thing by tapping UI selectors.

**Live video.** Only Gemini Live consumes frames inside the app (`EyevueVideoFrameOutput` decodes the RTSP stream to bitmaps). Separately, `media/rtsp/GlassesRtspRelay.kt` re-serves the glasses' stream at `rtsp://127.0.0.1:8554/live/` while live preview is on, and the EyeVue foreground service notes it is there "for other apps". It has no authentication.

## 2. Why it feels unreliable

1. **Your agents are not in the loop.** Local Agent plans with CyanBridge's own model setting. There is no API that an external agent (Termux script, OpenClaw, HearthAI, another app) can call to get a photo or frames.
2. **Media travels by driving other apps' UI.** The Gemini/ChatGPT handoff depends on AutoInput selectors that break whenever those apps change their layout, and on the phone being unlocked.
3. **Every step is a cross-app broadcast with a timeout.** Observe waits 8 s, execute waits 25 s, screenshots ride inside an intent extra as base64 and are capped at 1 MB. Tasker and AutoInput each need their own Accessibility grant, and battery or background limits can delay either.
4. **No version check for the Local Agent Tasker project.** Gemini and ChatGPT profiles have a handshake; Local Agent, AutoDiary and Visual Diary do not (see `TASKER_INTEGRATION_DESIGN.md`), so a stale import fails with a bare timeout.
5. **Known bugs on this path** (from the Dec 1 audit; fixes are in draft PR #1, not merged): resuming after an approval can crash the foreground service, voice approval acts on the oldest pending request, timed-out approvals stay pending.
6. **The live relay is open to every app** while preview runs, and `MainActivity` accepts `tasker_command` extras such as `video_start`/`record_start` from any app (PR #1 closes the second one).

## 3. Where the media comes from (what a gateway would reuse)

| Need | Existing code |
|---|---|
| Take a photo now, get JPEG bytes | `glasses/GlassesAiPhotoCapture.capture(quality)` (HeyCyan, EyeVue, TuneBuds, Mentra) |
| Photo from the glasses' own button | `GeminiLiveGlassesImageCapture.captureFromHardwareButton`, `ManualGlassesPhoto` |
| Photos/videos already synced | MediaStore, `DCIM/CyanBridge` (`media/SyncedMediaFolder.kt`, `media/sync/GlassesMediaSyncCoordinator.kt`) |
| Start/stop live video | `EyevueGlassesLiveConnection.open/close`, `EyevueLiveForegroundService` |
| Live RTSP for many viewers | `GlassesRtspRelay` (one upstream session, independent loopback clients) |
| Live frames as bitmaps | `EyevueVideoFrameOutput` (headless libVLC to `ImageReader`) |
| Consent model to copy | `shared/.../plugins/mentra/MiniappPermissions.kt` (declared + granted per app) |

CyanBridge binds only its own process to the glasses' Wi-Fi (`bindProcessToNetwork`), so other apps keep their normal internet route while live video runs. Loopback (`127.0.0.1`) is reachable by every app on the phone.

## 4. Options

### A. Localhost gateway: HTTP + WebSocket, plus the existing RTSP (recommended)

CyanBridge runs a small server on `127.0.0.1` that paired agents call with a token.

- Works with anything that can make an HTTP request: Termux (Python, Node, curl, ffmpeg), OpenClaw and similar agents, or a native app.
- Real bytes, no UI scraping, no broadcast size limit, no Tasker.
- Push events (glasses button pressed, photo synced, live started) over a WebSocket, so an agent can react to the glasses.
- Cost: one more foreground service and a small server dependency; needs careful auth because every app and the browser can reach loopback.

### B. Android IPC: ContentProvider + bound service with a custom permission

- Good for native Android agent apps: photos via `content://` URIs with per-call grants, commands via a bound service guarded by a `signature` or user-granted `dangerous` permission.
- Poor fit for live video (pipes over `ParcelFileDescriptor` are awkward) and for Termux or script agents, which cannot easily receive intents or bind services.

### C. Keep Tasker in the middle, but harden it

- Add a version handshake for the Local Agent project, pass file URIs instead of base64, raise timeouts.
- Smallest change, but keeps every fragility in section 2 and still has no live video path.

### D. MCP server

Not a separate transport: an MCP endpoint (`/mcp`, streamable HTTP) on top of option A, exposing the same operations as tools for agents that speak MCP.

## 5. Recommended design: option A, then MCP on top

### 5.1 API (all on `127.0.0.1:8790`, port configurable)

| Method and path | Scope | What it does |
|---|---|---|
| `GET /v1/status` | any | Glasses model, connected, battery, live on/off, granted scopes |
| `POST /v1/photo?quality=high` | `photo.capture` | Takes a photo now, returns `image/jpeg` |
| `GET /v1/photos?since=<ms>&limit=20` | `photos.read` | Recent synced photos/videos (id, time, type, size) |
| `GET /v1/photos/{id}` | `photos.read` | The file bytes |
| `POST /v1/live/start`, `POST /v1/live/stop` | `live.control` | Starts or stops glasses live mode |
| `GET /v1/live/frame?w=640` | `live.view` | Latest decoded frame as JPEG |
| `GET /v1/live/mjpeg?fps=2&w=640` | `live.view` | MJPEG stream, easy for Python/OpenCV/ffmpeg |
| `GET /v1/live/rtsp` | `live.view` | Returns `rtsp://127.0.0.1:8554/live/<token>/` for full-rate video |
| `WS /v1/events` | `events` | `button_photo` (with photo id), `photo_synced`, `live_started`, `live_stopped`, `glasses_disconnected` |
| `POST /mcp` (phase 3) | per tool | MCP tools: `take_photo`, `list_recent_media`, `get_live_frame`, `start_live`, `stop_live` |

Example from Termux:

```sh
curl -sf -H "Authorization: Bearer $CB_TOKEN" -X POST http://127.0.0.1:8790/v1/photo -o now.jpg
ffmpeg -rtsp_transport tcp -i "$(curl -sf -H "Authorization: Bearer $CB_TOKEN" http://127.0.0.1:8790/v1/live/rtsp)" -vf fps=1 frame_%04d.jpg
```

### 5.2 Security (gating camera access)

- **Off by default.** A toggle under Native Plugins, "Agent access".
- **Paired agents, not one shared key.** "Add agent" creates a named client with a random 32-byte token and chosen scopes; tokens live in `EncryptedSharedPreferences` (and are added to the backup exclusions), compared in constant time, revocable one by one.
- **Loopback only.** Bind `127.0.0.1`, never `0.0.0.0`.
- **Browser defense.** Reject any request whose `Host` is not `127.0.0.1:<port>` or `localhost:<port>` (stops DNS rebinding) and any request carrying an `Origin` header; send no CORS headers. A web page in Chrome then cannot use the gateway even if it guessed a token.
- **Visible use.** While any agent is capturing or viewing live, the foreground notification says which agent and has a Stop button. Optional per-agent "ask me each time" for `photo.capture`.
- **Rate limits.** For example 1 photo per 2 s and at most 5 fps of MJPEG per client.
- **RTSP relay gets a token too.** `GlassesRtspRelay` serves only `/live/<token>/` once the gateway is on; the in-app preview uses its own internal token.
- **Close the other camera doors first.** Merge PR #1 (external `tasker_command` ignored) and give the AutoDiary/VisualDiary Tasker receivers the same callback-token check `TaskerAgentBridge` already uses.

### 5.3 Code changes

New package `app/src/main/java/com/fersaiyan/cyanbridge/agentgateway/`:

- `AgentGatewayService.kt`: foreground service (`connectedDevice`) that owns the server, notification and wake/Wi-Fi locks; started by the toggle.
- `AgentGatewayServer.kt`: routes in 5.1. Use Ktor server CIO (coroutines, WebSocket built in; new dependency `io.ktor:ktor-server-cio` and `ktor-server-websockets`). Hand-rolling HTTP and WebSocket like the RTSP relay is possible but not worth it.
- `AgentGatewayAuth.kt`: clients, scopes, token checks, Host/Origin checks, rate limits.
- `AgentMediaSource.kt`: adapters over existing code. Photo: `GlassesAiPhotoCapture.capture`. Recent media: MediaStore query on `SyncedMediaFolder.relativePath`. Live: start via `EyevueGlassesLiveConnection` (or the existing live manager), then a headless libVLC player on the relay URL feeding `EyevueVideoFrameOutput` into a latest-frame buffer that is JPEG-encoded on request. The relay already supports several viewers, so the in-app preview and agents can watch at once.
- `AgentGatewayEvents.kt`: a `SharedFlow` fed from the hardware photo path (`ManualGlassesPhoto` acquisition), `GlassesMediaSyncCoordinator` completion and live start/stop.

Shared module `shared/src/commonMain/kotlin/com/fersaiyan/cyanbridge/shared/agentgateway/`:

- `AgentGatewayProtocol.kt`: scopes, paths, event JSON, MCP tool schemas, plus `commonTest` unit tests.
- `ui/AgentAccessScreen.kt`: toggle, paired-agent list, add (shows token once with Copy), scopes, revoke, "ask each time".

Edits:

- `media/rtsp/GlassesRtspRelay.kt`: optional required path token; reject other paths with 404.
- `AndroidManifest.xml`: the service (`exported="false"`), `FOREGROUND_SERVICE_CONNECTED_DEVICE` already present for other services.
- `shared/.../ai/GlassesAssistantRoute`: new route `EXTERNAL_AGENT`. When chosen, the glasses' AI button sends `button_photo` plus the transcribed question as an event to subscribed agents instead of the Tasker handoff. This is the direct replacement for the path that feels flaky.
- `app/build.gradle`: the Ktor dependencies.

### 5.4 Phasing

1. **PR A**: gateway service, auth, pairing UI, `/v1/status`, `/v1/photo`, `/v1/photos`, `/v1/events`. Tests: auth and Host/Origin checks, scope gating, rate limits (JVM tests), one HIL test that takes a photo through the gateway.
2. **PR B**: live control, `/v1/live/frame`, MJPEG, tokenized RTSP.
3. **PR C**: `EXTERNAL_AGENT` assistant route and the `/mcp` endpoint.

## 6. What each of your agents can actually accept

The consumer assistant apps (ChatGPT, Gemini, Grok, Claude Duet) have no local API that another app can call, and their own live camera modes use the phone's camera only. There is no supported way on a stock Pixel to make the glasses appear as the phone's camera to them. So live video from the glasses can reach a model only through a developer API or an agent you control, never through those apps.

| Agent | Photos | Live video | How |
|---|---|---|---|
| OpenClaw | Yes | Yes, as sampled frames (or full RTSP if it runs on the phone) | An OpenClaw plugin or skill that calls the gateway (`/v1/photo`, `/v1/live/frame`, `/v1/events`). If OpenClaw runs on the phone (Termux), it reaches `127.0.0.1` directly. If it runs on a computer, the gateway needs an opt-in tailnet listener (Tailscale, which StudioBridge already uses) with the same token checks. Best fit overall. |
| Gemini | Yes | Yes, already | CyanBridge's built-in Gemini Live client already streams glasses frames to the Gemini Live API (`GeminiLiveVisionController`, `LIVE_FRAMES`). The Gemini app itself only takes shared photos, which is the flaky Tasker path today. |
| ChatGPT | Yes, by share | Not in the app | The app takes a shared image (today's direct-share path, which works without Tasker when the phone is unlocked). Live only by sending sampled frames to the OpenAI API with your own key, which CyanBridge's remote OpenAI-compatible provider could do. API use is billed. |
| Grok | Yes, by share (if the app accepts images from the share sheet) | Not in the app | Same shape as ChatGPT: share for photos; frames only through xAI's API with your own key, billed. |
| Claude Duet | Yes, a photo you send it | No | No local API on the phone. A photo can reach it the ordinary way (you send it in a message); it cannot watch a stream. |
| Muse | Unknown | Unknown | Not sure which Muse app this is; needs the app's name or link before it can be planned. |

What this means for the design: the gateway in section 5 serves OpenClaw (and any script) directly. For the apps, the practical improvement is a dependable **share** step (drop the AutoInput fallback, make the share the only path, and tell you plainly when the phone is locked) plus an "API" route per provider for live frames, built on the existing `AgentInferenceRouter` remote provider and Gemini Live code.

### 5.5 Open questions

- Should OpenClaw reach the gateway over your tailnet (OpenClaw on a computer), or will it run on the phone?
- Should agents be able to start live video by themselves, or only watch when you started it?
- Do you want audio as well (the relay keeps both RTP tracks, so RTSP already carries it)?
