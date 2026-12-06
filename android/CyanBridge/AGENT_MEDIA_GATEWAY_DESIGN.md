# Agent Media Link: giving your agents glasses photos and live video

Status: design only, nothing implemented. Written Dec 6, 2026 against `main` at `b655f5d`, revised the same day after Chris said OpenClaw runs on a gateway on a computer and named Muse by Meta.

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

## 3. Where the media comes from (what the link would reuse)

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

`InternetRoute` (`network/InternetRoute.kt`) already opens sockets on the phone's internet network while that binding is in place, so CyanBridge itself can still reach the internet, or a tailnet, during live video. StudioBridge (`studiobridge/StudioBridgeClient.kt`) already keeps an outbound WebSocket to a desktop over Tailscale.

## 4. Options

Your agents are OpenClaw (on a gateway on a computer), ChatGPT, Grok, Gemini, Claude Duet and Muse by Meta. Only OpenClaw is software you control, so it is the one a real media link can serve. Section 6 covers the others.

### A. Outbound agent link from the phone to OpenClaw over Tailscale (recommended)

CyanBridge dials out a WebSocket to an OpenClaw plugin on the computer, over the tailnet. The plugin turns that link into OpenClaw tools and events.

- Nothing on the phone listens on any network, so no other app or device can reach the glasses camera through it.
- Works at home and away (Tailscale handles NAT and cellular), and reuses the pattern StudioBridge already runs.
- Frames and photos travel as binary WebSocket messages; button presses arrive as events the moment they happen.
- Cost: a plugin to write on the OpenClaw side, Tailscale on both devices.

### B. Phone listens on its tailnet address; OpenClaw pulls

A small HTTP server plus the RTSP relay listen on the phone's `100.x` tailnet address, and OpenClaw calls them.

- Simplest for full-rate video: `ffmpeg` on the computer can pull `rtsp://<phone-tailnet-ip>:8554/live/<token>/` directly.
- The phone needs an open port (tailnet only), and whether an inbound socket answers correctly while the process is bound to the glasses' Wi-Fi is unverified on Android; it needs a device test.

### C. Loopback-only gateway on the phone

The first draft of this design: an HTTP/WebSocket API on `127.0.0.1`. It only helps agents that run on the phone (Termux scripts), which none of yours do today. Worth keeping as a later add-on, not the first step.

### D. Keep Tasker in the middle, but harden it

Version handshake for the Local Agent project, file URIs instead of base64, longer timeouts. Smallest change, keeps every fragility in section 2, and has no live video path.

## 5. Recommended design: option A

### 5.1 Shape

```
Glasses --BLE/Wi-Fi--> CyanBridge (phone) ==wss over tailnet==> OpenClaw plugin (computer) --> OpenClaw tools/events
```

- **Who dials:** the phone. `AgentLinkClient` connects to `ws://<computer>.<tailnet>.ts.net:<port>/cyanbridge` using `InternetRoute.socketFactory` and `InternetRoute.dns`, so it keeps working while CyanBridge is bound to the glasses' hotspot. Reconnects with backoff, like `StudioBridgeClient`.
- **Messages:** JSON-RPC-style requests from the plugin (`take_photo`, `list_recent_media`, `get_media`, `live_start`, `live_stop`, `frames_subscribe {fps, width}`, `frames_unsubscribe`, `status`), replies from the phone, and phone-initiated events (`button_photo`, `photo_synced`, `live_started`, `live_stopped`, `glasses_disconnected`). Images go as binary messages with a small header (request id, media type, timestamp).
- **OpenClaw side:** a TypeScript plugin, like graph-dispatch, that listens on the computer's tailnet address only and exposes the requests above as agent tools, plus the events as triggers. Check OpenClaw's current plugin API for how a plugin registers tools and a long-lived listener; that part is not designed here.

### 5.2 Live video across the hop

Vision models take images, not video streams, so the default is sampled frames.

- **Frames (default):** the phone decodes the relay with the existing headless `EyevueVideoFrameOutput`, keeps the latest frame, and sends JPEGs at the rate the plugin asks for (for example 1 fps at 640 px wide, roughly tens of KB per frame). Cheap over cellular, and each frame is ready to hand to a model.
- **Full video (optional, later):** forward the relay's RTP packets over the same WebSocket and have the plugin re-serve them as RTSP on the computer, so `ffmpeg` or a recorder there sees normal RTSP. No re-encoding on the phone. Bitrate is whatever the glasses send (not measured yet). Option B is the shortcut if a device test shows inbound tailnet sockets work during live mode.
- **Latency:** a direct tailnet path on the same Wi-Fi adds little; over cellular, or through a Tailscale relay server, expect more. Measure before promising "live".
- **Battery:** live mode already holds a Wi-Fi lock and wake lock in `EyevueLiveForegroundService`; decoding frames adds CPU. Frames stop when the plugin unsubscribes, and live mode stops when nobody is watching unless you started it yourself.

### 5.3 Security (gating camera access)

- **Off by default.** A toggle under Native Plugins, "Agent link".
- **Tailnet only, never public.** The plugin binds to the computer's tailnet address; a Tailscale ACL can limit that port to the phone. Tailscale's WireGuard tunnel encrypts the traffic.
- **Pairing both ways.** The plugin prints a one-time pairing code; you enter or scan it in CyanBridge, which stores the computer's tailnet name and a random 32-byte token in `EncryptedSharedPreferences` (and adds it to the backup exclusions). Each side proves the token on connect, so another tailnet device cannot pose as either end. Revoke from the phone at any time.
- **The phone decides.** Scopes (`photo.capture`, `media.read`, `live.view`, `live.control`, `events`) are enforced in CyanBridge, not in the plugin. Optional "ask me each time" for photos and for starting live mode.
- **Visible use.** While the link is capturing or streaming, the foreground notification says so and has a Stop button.
- **Rate limits.** For example one photo per 2 s and at most 5 fps of frames.
- **Close the other camera doors.** Merge PR #1 (external `tasker_command` ignored), give the AutoDiary/VisualDiary Tasker receivers the callback-token check `TaskerAgentBridge` already uses, and put a token on the loopback RTSP relay (`/live/<token>/`) so other phone apps cannot watch it.

### 5.4 Code changes

New package `app/src/main/java/com/fersaiyan/cyanbridge/agentlink/`:

- `AgentLinkService.kt`: foreground service (`connectedDevice`) owning the connection, notification and Stop action; started by the toggle.
- `AgentLinkClient.kt`: OkHttp WebSocket (already a dependency, so nothing new to add) over `InternetRoute`, reconnect with backoff, token handshake.
- `AgentLinkDispatcher.kt`: request routing, scope checks, rate limits, "ask each time" prompts.
- `AgentMediaSource.kt`: adapters over existing code. Photo: `GlassesAiPhotoCapture.capture`. Recent media: MediaStore query on `SyncedMediaFolder.relativePath`. Live: start via `EyevueGlassesLiveConnection` (or the existing live manager), a headless libVLC player on the loopback relay URL feeding `EyevueVideoFrameOutput` into a latest-frame buffer, JPEG-encoded on request. The relay already serves several viewers, so the in-app preview and the link can watch at once.
- `AgentLinkEvents.kt`: a `SharedFlow` fed from the hardware photo path (`ManualGlassesPhoto` acquisition), `GlassesMediaSyncCoordinator` completion and live start/stop.

Shared module `shared/src/commonMain/kotlin/com/fersaiyan/cyanbridge/shared/agentlink/`:

- `AgentLinkProtocol.kt`: message types, scopes, binary frame header, plus `commonTest` unit tests.
- `ui/AgentLinkScreen.kt`: toggle, pairing (code or QR), computer name, scopes, "ask each time", revoke.

Edits:

- `media/rtsp/GlassesRtspRelay.kt`: optional required path token; other paths get 404.
- `AndroidManifest.xml`: the service, `exported="false"`.
- `GlassesAssistantRoute`: a new route `AGENT_LINK`. When chosen, the glasses' AI button sends the photo and the transcribed question to OpenClaw as a `button_photo` event, and OpenClaw's answer can come back as a `speak` message that CyanBridge reads aloud through the existing `AssistantSpeaker`. This replaces the Tasker handoff for the button.

New repository or folder for the OpenClaw plugin (TypeScript): listener, pairing, tools, events, optional RTSP re-serve.

### 5.5 Phasing

1. **PR A (phone)** plus a minimal plugin: pairing, `status`, `take_photo`, `list_recent_media`, `get_media`, events. Tests: protocol and scope checks (JVM), one device test taking a photo from the computer.
2. **PR B:** live control and frames.
3. **PR C:** `AGENT_LINK` assistant route with spoken answers; optional full-video forwarding.

## 6. What each of your agents can actually accept

The consumer apps (ChatGPT, Gemini, Grok, Claude Duet, Muse) have no local API that another app can call, and their live camera modes, where they have one, use the phone's own camera. There is no supported way on a stock Pixel to make the glasses appear as the phone's camera to them. So live video from the glasses can reach a model only through a developer API or an agent you control.

| Agent | Photos | Live video | How |
|---|---|---|---|
| OpenClaw (computer) | Yes | Yes, as frames; full video later | The agent link in section 5. |
| Gemini | Yes | Yes, already | CyanBridge's built-in Gemini Live client already streams glasses frames to the Gemini Live API (`GeminiLiveVisionController`, `LIVE_FRAMES`). The Gemini app itself only takes shared photos, the flaky Tasker path today. |
| ChatGPT | Yes, by share | Not in the app | The app takes a shared image (today's direct-share path works without Tasker when the phone is unlocked). Live only by sending frames to the OpenAI API with your own key, billed. |
| Grok | Yes, by share, if the app accepts images from the share sheet | Not in the app | Same shape as ChatGPT; frames only through xAI's API with your own key, billed. |
| Claude Duet | Yes, a photo you send it | No | No local API on the phone; it cannot watch a stream. |
| Muse by Meta | Not confirmed | No | Muse's custom connectors run in Meta's cloud and can only reach services at a public URL, not your laptop or phone (per a Nov 22, 2026 guide quoting Meta's help pages). Its video chat is an avatar of the agent, not a camera feed in. No public API for sending it images was found. Meta says glasses support works through a wake word; no camera feed is described. Not recommended: reaching it would mean putting the glasses camera on the public internet. |

For the apps, the practical fix is a dependable share step: drop the AutoInput fallback, make the share the only path, and say plainly when the phone is locked. OpenClaw can also be the bridge: once it has the frames, it can call whichever model API you choose.

## 7. Open questions

- Should OpenClaw be able to start live video by itself, or only watch when you started it?
- Do you want audio too? The relay keeps both RTP tracks, so full-video forwarding would carry it.
- Is Tailscale already on the phone and the OpenClaw computer?
