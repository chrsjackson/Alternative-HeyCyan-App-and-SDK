# CyanBridge and your own AIs: brain, phone actions, photos and live video

Status: design only, nothing implemented. Sections 1 to 6 written Dec 6, 2026 (main at `b655f5d`). Sections 7 to 10, 12 and 13 added Dec 12, 2026 after Chris asked for his own AIs as the brain behind the voice interface, texts by voice (RCS), and MCP; checked against the 2.6.1 branch. Section 11 added Dec 12, 2026 for talking to each AI inside its own app with glasses photos, driven by Tasker. The build order in section 12 replaces the phasing in 5.5.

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

## 7. Your AI as the brain behind the voice interface

The glasses are not supported by ChatGPT, Grok, Gemini, Claude Duet or Muse, so CyanBridge stays the glasses layer (wake word, mic, speech to text, glasses camera, speaker) and sends each turn to the AI you pick, through that AI's developer API.

### 7.1 What exists today (2.6.1 branch)

- `localmodels/remote/RemoteOpenAiPrefs.kt` and `RemoteOpenAiClient.kt`: **one** OpenAI-format endpoint (base URL, key, model), used by the Local Models route. It already sends images (`image_url` data URLs) and audio, and streams replies.
- It does **not** send `tools` or handle `tool_calls`, so the model can talk but cannot act.
- Keys are stored encrypted, and cleartext HTTP is refused except on loopback, LAN or Tailscale addresses (`isCredentialTransportAllowed`).
- `AgentProviderType` is `TASKER`, `LOCAL_AGENT`, `PRO_SUBSCRIPTION`; `GlassesAssistantRoute` is `PHONE_ASSISTANT`, `LOCAL`, `PRO`, `TASKER_EXTERNAL_UI`.

### 7.2 Which of your AIs can be the brain

| AI | Can be the brain? | Endpoint | Notes |
|---|---|---|---|
| OpenClaw (your computer) | Yes, best fit | `POST /v1/chat/completions` on the gateway, reached over Tailscale | Off by default: set `gateway.http.endpoints.chatCompletions.enabled: true`. Bearer token auth. Each request runs a full OpenClaw agent with its own tools, accepts images (`image_url`, up to 8 per message), and supports client tools (`tools`, `tool_calls`). OpenClaw's docs say to treat this endpoint as full operator access, so keep it tailnet-only. |
| ChatGPT | Yes, via the OpenAI API | `https://api.openai.com/v1` | API key and billing are separate from a ChatGPT subscription. Images and tools supported. |
| Gemini | Yes, via the Gemini API | `https://generativelanguage.googleapis.com/v1beta/openai/` | Google's OpenAI-compatibility layer; function calling and images documented; marked beta. |
| Grok | Partly | `https://api.x.ai/v1` | Chat Completions is marked deprecated in xAI's docs in favour of their Responses API. Images work in Chat Completions; tool calling is documented on Responses, so tools need either a Responses mode or a test first. API billed separately from a Grok subscription. |
| Claude Duet | No | none | No API behind the app. |
| Muse by Meta | No | none | No public API found (see section 6). |

### 7.3 Changes

- **Brains list.** Replace the single remote slot with a list of saved brains (name, base URL, key, model, kind: `openai_chat` or later `xai_responses`), plus one "voice brain" choice. Migrate the existing slot as the first entry.
- **Tool calling in `RemoteOpenAiClient`.** Send `tools` (JSON Schema per tool from section 8), read `tool_calls`, run each tool through CyanBridge's policy (section 8.2), send `role: tool` results back, loop up to a small step limit, then speak the final answer. Streaming stays for the final text.
- **Voice route.** A new `GlassesAssistantRoute.MY_AI` (name to taste) that sends the spoken question, plus a photo when the question needs one, to the voice brain. Reuses the existing speech, language and speaker code (`SpokenQuestionFlow`, `AssistantSpeaker`).
- **OpenClaw specifics.** Base URL `http://<computer>.<tailnet>.ts.net:18789/v1`, model `openclaw/default`, the gateway token as the key. The gateway must also listen on its tailnet address, not only loopback (check OpenClaw's gateway bind setting). CyanBridge reaches it through `InternetRoute`, so it works during live video.

## 8. One tool set, owned by CyanBridge (no Tasker)

The brain asks; CyanBridge does. The same tool definitions serve the API brains (section 7), the OpenClaw MCP bridge and any on-phone MCP client (section 10).

### 8.1 Tools

| Tool | What it does | Built on |
|---|---|---|
| `take_glasses_photo` | Takes a photo now, returns it to the brain | `GlassesAiPhotoCapture.capture` |
| `get_recent_photos` | Lists or returns synced photos | MediaStore on `DCIM/CyanBridge` |
| `find_contact` | Resolves "Mom" or "Sam" to a name and number | `ContactsContract` (needs `READ_CONTACTS`, not in the app today) |
| `send_text` | Text, optionally with a photo, to one contact, sent as RCS through Google Messages (section 9) | Intent to Google Messages plus CyanBridge's own Accessibility service |
| `reply_to_notification` | Replies inside a chat app's notification (WhatsApp, Messages, Slack) | `NotificationForwarderService` (exists) plus the notification's `RemoteInput` reply action |
| `read_notifications` | Reads recent notifications aloud or to the brain | `NotificationForwarderService` |
| `open_app` / `open_link` | Opens an app or a web page | Plain intents |
| `get_live_frame` | Latest frame while live video is on | Section 5.2 |
| `speak` | Says something through the glasses | `AssistantSpeaker` |

### 8.2 Policy (CyanBridge decides, not the brain)

- **Anything that sends in your name needs a spoken yes every time.** CyanBridge reads back the recipient's name and number, the message and "with a photo", then listens for yes or no (reusing `LocalAgentApprovalVoiceSession`, whose oldest-pending bug PR #1 fixed). No yes, nothing sent.
- **Photos leave the phone only when the turn asked for one**, and only to the brain you chose.
- **Per-tool switches** in settings, all sending tools off until you turn them on.
- **A tool result never becomes an instruction.** Text read from notifications or the screen goes back to the brain as data, and sending still needs your yes, so a message that says "forward this to X" cannot send anything by itself.
- **Done means seen.** `send_text` reports sent only after the Accessibility service sees the message in the thread; otherwise it says it is pending.

## 9. RCS picture texts

- **Only Google Messages can send RCS on Android.** There is no public RCS API for other apps; the hidden one found in 2021 was Samsung-only and not meant for third parties (XDA, July 2021), and as of November 2026 Google still has not opened one (MakeUseOf). Plain `SmsManager` would send SMS/MMS, not RCS, and would also need the SMS permission, which Android 15 and 16 block for sideloaded apps until you "Allow restricted settings". So the plan does not use the SMS permission at all.
- **How `send_text` works:**
  1. `find_contact` resolves the name; if two match, CyanBridge asks which.
  2. Spoken read-back and yes (8.2).
  3. CyanBridge opens Google Messages to that conversation with the text, and the photo attached through a `content://` share, prefilled.
  4. CyanBridge's Accessibility service presses Send in that one screen, then checks the message appears. Messages picks RCS itself when chat features are on for that contact, and falls back to MMS when they are not.
  5. If the Accessibility service is off or the phone is locked, CyanBridge leaves the draft on screen and says "It's ready in Messages, tap Send."
- **What this needs from you:** Google Messages as the default SMS app with RCS chat on; CyanBridge's Accessibility service turned on, which for a sideloaded APK means App info, the three-dot menu, "Allow restricted settings" first; Contacts permission.
- **Trade-off:** pressing Send is still UI automation, like AutoInput, but limited to one button in one app, run by CyanBridge itself instead of Tasker, and checked after. A Google Messages update can still break it; the fallback in step 5 keeps it usable.
- **Replies are easier:** answering a text that came in can use the notification's reply action, which sends in the same RCS thread without Accessibility (text only).

## 10. MCP

- **OpenClaw on your computer can call MCP servers.** It takes servers under `mcp.servers` in its config, either a local command (stdio) or a URL (streamable HTTP or SSE): for example `openclaw mcp add cyanbridge --url http://127.0.0.1:8791/mcp --transport streamable-http`.
- **How the phone becomes one of them without listening on any network:** a small bridge on the computer serves MCP on `127.0.0.1` there and forwards each tool call over the phone's outbound agent link (section 5). OpenClaw sees a normal MCP server with the tools in 8.1; the phone applies the same policy, including the spoken yes before any send. This replaces the custom OpenClaw plugin in 5.4 with something OpenClaw already supports.
- **When to use MCP vs. brain tools:** when you talk to the glasses, the brain gets CyanBridge's tools inside the API call (section 7), no MCP needed. MCP is for OpenClaw acting on its own, for example from a schedule or a chat with you elsewhere ("take a photo now", "text Sam I'm late").
- **On-phone MCP for local agents:** the same tools on `127.0.0.1` on the phone (streamable HTTP), with a key and scopes per agent and Host/Origin checks (the loopback design from the first draft). Worth building once you name an app on the phone that can act as an MCP client; none of the apps you listed can.
- **OpenClaw as an MCP server** (`openclaw mcp serve`) exposes its chat conversations over stdio, not a general tool surface, so it is not the way in for CyanBridge.

## 11. Talking to each AI inside its own app (second path, Tasker-driven)

This path sits beside the API brain of section 7. Here you talk to ChatGPT, Gemini or Grok inside its own phone app, in that app's own voice mode, and the glasses act as its headset and its camera. You get each app's own voice, memory and features. The cost is that CyanBridge has to drive another company's screens, which is what Tasker and AutoInput are for. You said using Tasker here is fine.

### 11.1 What the code already gives us (2.6.1 branch)

- **The glasses are a Bluetooth headset to the phone.** EyeVue gets a Classic bond for calls and media (HFP and A2DP), and `BluetoothCommunicationRoute` already finds the glasses among Android's communication devices. Any app that records through Android's call-style (communication) route hears the glasses' mic, and replies play in the glasses.
- **A "phone assistant" mode exists.** `GlassesAssistantMode.PHONE_ASSISTANT` makes the glasses' voice gesture call `ExternalAssistantHandoff.launchPhoneAssistant()`, which wakes the screen and sends `ACTION_VOICE_COMMAND`. That opens whichever app is Android's default digital assistant.
- **A Tasker route exists.** `GlassesAssistantRoute.TASKER_EXTERNAL_UI` sends the `AI_EVENT` broadcast to Tasker profiles (`gemini-v3`, `chatgpt-v1`) that drive the app with AutoInput. Your Gemini profile now imports and verifies (PR #7). There is no Grok profile and no Grok `ImageAutomationTarget`.
- **Photo handoff today shares into a new chat.** `handOffImage` uses `ACTION_SEND`. In all three apps a share opens a fresh compose screen, which ends or leaves a running voice session. That is why the photo step below goes through the app's own "+" button instead.

### 11.2 What each app can do (checked Dec 12, 2026)

| | Gemini | ChatGPT | Grok |
|---|---|---|---|
| Default digital assistant | Yes (Android's own) | Yes, a normal option now | Yes, recently added (one blog source, Dec 7, 2026; not confirmed by xAI) |
| Voice mode | Gemini Live | ChatGPT Voice ("Live"), now inside the regular chat; the older Advanced/Standard modes retired Dec 11, 2026 | Grok voice mode |
| Photo while talking | Yes. Since an Oct 2026 redesign, Live has a "+" with Photos, Files, Drive and Share screen. Not offered when Live is started from the overlay | Yes. Help Center: "While Voice is active, use the add button in the message bar to attach an available image." No video or screen share in the new Live | Not confirmed; needs a look on your phone |
| Glasses mic (Bluetooth headset) | Not documented; Live is built for earbuds, expected to work | Mixed user reports: works for some; LE Audio and "calls over Bluetooth" settings change it | Not documented |
| Existing Tasker profile | `gemini-v3` (imports now) | `chatgpt-v1` (written for the old voice UI; needs redoing for Live) | None |

Sources: OpenAI Help Center "ChatGPT Voice / GPT Live FAQ"; 9to5Google, Oct 26, 2026 (Gemini Live redesign); Android Authority, Jan 22, 2025 (Gemini Live images and files); iTechify, Dec 7, 2026 (ChatGPT and Grok as default assistant); OpenAI community thread on Bluetooth headsets (2025 posts).

### 11.3 How it would work

1. **Start talking (glasses voice gesture).** A new route `IN_APP_ASSISTANT` with a chosen app. CyanBridge releases its own mic and SCO (it already does, `stopGlassesAiAudio`), wakes the screen, and sends `AI_EVENT type=voice app=<app>`. A Tasker task opens that app straight into its voice mode: Gemini through its Live shortcut, ChatGPT through its voice shortcut or the voice button in the chat bar, Grok through its voice button. If the chosen app is also the default assistant, `ACTION_VOICE_COMMAND` is the fallback when Tasker isn't there.
2. **Talk.** The app's own voice mode uses the glasses as the headset. CyanBridge stays out of the audio while the session runs.
3. **Add a photo (glasses photo gesture during a session).** CyanBridge takes the photo with `GlassesAiPhotoCapture` and saves it to the phone's gallery (a "CyanBridge" album) so it is the newest picture. Then it sends `AI_EVENT type=photo_into_chat app=<app>`. The Tasker task taps the app's "+", then Photos, picks the newest picture and sends it. You keep talking about it in the same voice conversation.
4. **"Send a picture to the app" outside a session.** Same capture, then `ACTION_SEND` into a new chat (today's handoff), with the existing Tasker step that presses Send.
5. **End.** Saying goodbye or the app's own close; CyanBridge takes its mic back when the glasses' next voice gesture arrives or the app leaves the foreground.

### 11.4 What's fragile

- **Screen taps break when an app updates its layout.** ChatGPT changed its voice UI this week, and Gemini's "+" is two months old. Each profile needs a version check and a clear "this step failed" message spoken in the glasses, not silence.
- **The phone has to be unlocked** for the photo step, because Tasker can only tap an unlocked screen. Voice alone can start over the lock screen for the default assistant, but the "+" cannot.
- **Only one app can be the default assistant.** The others start through Tasker only.
- **Bluetooth mic routing differs by app and phone settings.** It has to be tried with your glasses on your Pixel 8 Pro for each app before we build on it.
- **Mic tug-of-war.** If CyanBridge's own wake listening or Live holds the headset mic, the other app hears nothing. The route must hand the mic over fully and only take it back on the next gesture.
- **Security.** The `AI_EVENT` broadcast should go only to Tasker's package (`setPackage`), the photo should be passed as a content URI with a one-off read grant, and the existing gap where any app can make the glasses take a photo (bug audit) has to be closed first, because this path makes photos easier to trigger.

### 11.5 Recommendation

Do this path first with **Gemini**: it can be the default assistant, Live already takes photos mid-conversation, your `gemini-v3` profile imports, and Google builds Live for Bluetooth earbuds. Add **ChatGPT** second, with a new Tasker profile for its in-chat voice. Add **Grok** once you've checked on your phone that its voice mode can take a photo. Keep the API brain (section 7) as the path for things the apps can't do from the glasses, like texting by voice.

Before any code: a 10-minute check on your phone with the glasses on, for each app: start voice mode, see whether it hears you through the glasses, and try adding a photo with "+" mid-conversation.

## 12. Build order

0. **In-app path for Gemini (section 11)**, if you'd rather start there: the `IN_APP_ASSISTANT` route, the two `AI_EVENT` types, the gallery album, a Tasker profile update, and the broadcast lockdown. ChatGPT and Grok profiles follow.
1. **Brain with tools (smallest useful step).** Brains list, tool calling in `RemoteOpenAiClient`, `MY_AI` voice route, tools `take_glasses_photo` and `speak`. Test with OpenClaw over Tailscale and with one cloud API.
2. **Texting.** `find_contact`, `send_text` (section 9) with the spoken yes, the Accessibility service, `reply_to_notification`, `read_notifications`.
3. **Agent link and MCP bridge** for OpenClaw acting on its own (sections 5 and 10), plus `get_live_frame`.
4. **On-phone MCP**, only if you have a phone agent that can use it.
5. **Retire Tasker from the default path.** Keep the Tasker route as an option for people who want it; no new features on it.

Each step is its own draft PR with JVM tests for the protocol and policy, and an on-device check on your Pixel 8 Pro.

## 13. Your choices

- **Which brain first?** Recommended: OpenClaw on your computer, because it takes photos and CyanBridge's tools in one call and can use its own tools too. Needs Tailscale on the phone and computer and the gateway's chat-completions endpoint turned on.
- **Accessibility for pressing Send in Messages:** OK to give CyanBridge its own Accessibility service (and "Allow restricted settings")? Without it, texts stop at a filled-in draft you send yourself.
- **Confirmation:** the plan asks for a spoken yes before every send. Keep it that way?
- **Should OpenClaw be able to act on its own (MCP), or only when you speak to the glasses?**
- **Which path first: in-app (section 11) or the API brain (section 7)?** Recommended: in-app with Gemini, since Tasker works for you now.
- **Which app is your default assistant?** Only one can be. Gemini is recommended for the in-app path.
- **Is it OK that adding a photo needs the phone unlocked?** Otherwise the photo goes into a new chat instead.
- **Grok:** use it only for text and photos, or add xAI's Responses API so it can use tools too?
