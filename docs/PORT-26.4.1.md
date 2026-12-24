# Immersive Portals Revamped on 26.4.1 — port notes

Branch `port/26.4.1`. Defaults: the `ipa_rapier` backend is off, `sessionOnly` is off, and Sable ships cross portals in one step with stock Sable physics.

## Rapier backend evaluation

### What exists upstream

The Rust sources and the Java declarations are already in the tree:

- `natives/Cargo.toml`: workspace `ipa_rapier` 0.1.0, Rust edition 2024, toolchain pinned to `nightly-2026-01-29`.
- `natives/marten`: Sable 2.0.6 (`ryanhcode/sable` commit `ad8b4d3`), unchanged.
- `natives/rapier`: IPSable 0.5.0 (`r2smith141/IPSable` commit `f5e0471d`): Sable 2.0.3's crate plus chart sharing across dimensions, image colliders, clip regions, portal rims and hardening.
- `natives/engine/rapier`: vendored `rapier3d` 0.32.0 from `ryanhcode/rapier` rev `38e92f117590862481a53df6fc69a5d893e29186` (the rev Sable pins), plus about 600 lines in 14 files for portal prefixes, contact constraints and velocity mapping.
- `scripts/build-natives.sh`: builds six targets (Linux, macOS, Windows; x86_64 and aarch64) in Docker with `cargo-zigbuild` and `cargo-xwin`. It expects built libraries in the old root path `src/main/resources/natives/ipa_rapier/`.
- `common/src/main/java/ipaeronautics/rapier/RapierExt.java`: 18 extra JNI functions. Sable's `Rapier3D` keeps its 53 Sable JNI names.
- Upstream `main` (NeoForge 1.21.1) has the full loader and physics hooks; they were not carried over to this branch.

### What blocks on 26.4.1

1. **No native libraries.** `common/src/main/resources/natives/ipa_rapier/` is absent, and the port Gradle build does not copy or check natives (no `checkNativesSource`, no `processResources` hook, no `SOURCE-HASH` handling). The build script still writes to `port-2641/src/main/resources/...`, not the port's `common`/`fabric` layout. The Docker images `ipa-build-zigbuild` and `ipa-build-xwin` are not built here; the host has no `rustc`, `cargo` or `zig` (Docker is available).
2. **The loader is disabled in Java.** `IPPhysicsBackend.isOwnBackendActive()` returns `false` hard-coded. The upstream loader (`decide`, `loadInPlaceOfSable`, native extraction, Sable version check, kill switch, classloader/Pym checks) and `MixinSableRapier3D_LoadLibrary` are missing. The upstream version check uses NeoForge `LoadingModList`/`FMLPaths`; here it must use Fabric or Sable's `SableLoaderPlatform` and accept the ported Sable version `2.0.6-port.1+mc26.4.1`, not only `2.0.6`.
3. **The shared-world physics loop is missing.** The `ipa_rapier` library runs every dimension as one chart of one native world, so Sable's per-level pipeline cannot step it independently. The upstream `IPFusedPhysicsStep` (422 lines), `IPSablePhysicsLoopHooks` (354 lines), `IPRapierColliderBakeryLevel`, `LevelBoundCollisionCallback`, `MixinSablePhysicsSystem_FusedStep`, `MixinSableServerContainer_FusedTick`, `MixinSableRapierPipeline_OwnBackend`, `MixinSableRapierBakery_LevelBound`, their accessors, and the image wake/ticket/elevator hooks are not ported. Their Sable 26.4.1 targets must be checked against the ported Sable classes (for example `ServerSubLevelContainer.tick` and `SubLevelPhysicsSystem.tickPipelinePhysics(ServerSubLevelContainer)` still exist).
4. **The straddle physics behaviour is unvalidated.** No ship has run with the custom library on 26.4.1 yet: image colliders, clip regions, portal rims, far-half collision, seats, handoff, scaled/Pym ships and mounted portals all need a real runtime test. JNI links by symbol name, not signature, so any mismatch between our build and Sable 2.0.6 on 26.4.1 is a JVM crash, not a compile error.
5. **Packaging and checks.** `imm_ptl_sable_compat.mixins.json` has optional `defaultRequire: 0`; the port's mixin checker/test suite has no native-backend coverage. Six-platform packaging, stale-native checks and CI cache keys would also need porting if this is meant for release.

### Honest estimate

- **Working Linux/Windows x86_64 port with basic ship straddle validated: 24–40 hours (3–5 working days).** Breakdown: native build/packaging 1–3 h; loader + Fabric/Sable version glue + load mixin 2–4 h; fused loop and accessors 5–9 h; remaining physics mixins 3–6 h; JNI/link and runtime debugging 8–14 h; regression tests and cleanup 3–5 h.
- **Full feature parity (Pym/scaled ships, mounted portals, all six platforms and CI): 35–55 hours**, with real risk of API or native ABI surprises in Sable's 26.4.1 port.

This is not a one-night patch.

## One-step fallback with client-side visual continuity

### Today's behaviour

`IPShipPortalTraversalImpl` scans every 4 ticks and moves a whole ship once its hull centre was in front of the portal and moved into it. The move is serialize-remove-reload into a free plot in the destination. The arrival pose is pushed `halfExtent + 2` blocks past the exit plane, and `IPSableBridge.moveThroughPortal` is called without a velocity, so `stopOnArrival` sets linear and angular velocity to zero. The ship is then suppressed until it leaves the portal. There is no straddle session and no far-half copy.

### Cost to make one-step look continuous

The render-side straddle code (cut plane, terrain/block-entity clipping, far-half entities, `IPStraddleClientSessions`, `IPStraddleHandoffLatch`) already exists and was tested with real sessions. A visual transition can reuse much of it, but it needs new glue because the latch currently only activates after a real straddle session ended in a hand-off.

- **Minimal server fixes first: 4–8 h.** Carry the ship's velocity through `moveThroughPortal` instead of calling `stopOnArrival`; call `IPShipThroughPortalSync.onShipArrived` and `resendLastPose` at the one-step arrival; send viewers the portal, entry/arrival pose and a short transition duration.
- **Observer visual transition: 12–20 h.** Add a client-only transition record (no server physics session): hold the old client copy, reuse the existing cut/far-half renderer to draw it sliding through the portal, and link it to the new destination copy with the handoff latch and mapped snapshots. Handle same-dimension portals, scaled portals, multiple viewers, disconnect/rejoin and duplicate-copy cleanup.
- **Rider camera and controls: +8–16 h.** The player on the ship still changes dimension with the server ship; hiding that transition for the rider needs a client camera/view hold through the portal and careful input and seat handling.
- **Testing/polish: 4–8 h** for observers, more with riders.

**Total: about 16–28 h (2–3.5 days) for a good observer-only transition; about 28–48 h (3.5–6 days) if riders' camera must stay continuous too.** This buys appearance only.

### What the fallback can never fix

- A ship truly present in both dimensions at once, with real collision, seats, block interaction or Create contraptions on the far half.
- Continuous physics on the far half: standing on it, mining or placing blocks there, pushing entities or terrain, stopping mid-portal, or a ship assembled already spanning the plane.
- Portals mounted on a crossing ship, scaled ships through the transition, and interactions between two ships on opposite sides.
- The server move still jumps the whole ship at one instant and brings it to rest on arrival. A visual ghost can hide the jump for a viewer, but it can desync under lag, high speed or a slow client, and it can never make the far half real.

## Recommendation for Killian

**Take the fallback route for the server now; do not port Rapier this cycle.**

- The default is already safe: `sessionOnly` stays OFF, the backend stays inactive, and stock Sable whole-ship crossings work.
- Rapier costs **24–40 h minimum** for a basic 26.4.1 port, with JNI and Sable API risk, and does not replace the fallback anyway. It is only worth starting if true far-half physics is a product requirement, and then it should be its own milestone with a real test window.
- If more polish is wanted, do it in two steps: first the **4–8 h** velocity + arrival-sync fix; then, only if observers complain, the **16–28 h** observer visual transition. Riders' continuous camera costs more (up to 28–48 h total) and still gives no real straddling.

Costs at a glance: keep current fallback **0 h**; make one-step arrive smoothly with velocity **4–8 h**; mask the jump for observers **16–28 h**; mask it for riders **28–48 h**; real Rapier straddle **24–40 h** basic, **35–55 h** full parity.

## Open test-harness item

- **W/S key injection is still open:** synthetic `xdotool` and Mutter RemoteDesktop key events do not reach the 26.4.1 client. The train test used `iptrain drive` (with `iptrain controls` toggled off so the client's empty input does not overwrite speed). Fix or replace the harness before claiming a real keyboard-control regression test.
