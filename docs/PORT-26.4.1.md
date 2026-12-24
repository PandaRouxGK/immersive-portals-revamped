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

### Current behaviour (velocity + arrival fix: done)

`IPShipPortalTraversalImpl` scans every 4 ticks and moves a whole ship once its hull centre was in front of the portal and moved into it. The move is serialize-remove-reload into a free plot in the destination. There is no straddle session and no far-half copy.

The velocity and arrival part of the fallback is now done. Before the move, `captureVelocity` reads the ship body linear and angular velocity (with `latestLinearVelocity`/`latestAngularVelocity` as fallback). `IPPortalSimilarity.of(portal)` maps linear velocity as a displacement (`mapDisplacement`) and angular velocity as a direction (`mapDirection`). `IPSableBridge.moveThroughPortal` receives this `Velocity` and sets it on the arrived ship body (and on the sub-level latest fields) instead of calling `stopOnArrival`; riders get the mapped velocity. The arrival pose is pushed along the exit content direction only by the hull's real extent in that direction plus a 1.1-block margin, then the existing `IPShipArrivalClearance` search handles terrain, portal and ship clearance and picks the final position. No `halfExtent + 2` push is used.

Riders of captured vehicles (player and villager) are now moved individually and remounted on the next tick: the old path teleported the vehicle with `teleportVehicleAcrossDimensions` but skipped its passengers as a "moved unit", so the passengers were left behind; the remount wait was also 10 ticks, which let a fast ship leave its riders behind. The carried velocity is kept on the arrived body.

The observer visual transition is **not done** and was not touched.

### Cost to make one-step look continuous

The render-side straddle code (cut plane, terrain/block-entity clipping, far-half entities, `IPStraddleClientSessions`, `IPStraddleHandoffLatch`) already exists and was tested with real sessions. A visual transition can reuse much of it, but it needs new glue because the latch currently only activates after a real straddle session ended in a hand-off.

- **Server fixes first: 4–8 h** (velocity carry + arrival placement now done; still open for visual continuity): call `IPShipThroughPortalSync.onShipArrived` and `resendLastPose` at the one-step arrival; send viewers the portal, entry/arrival pose and a short transition duration.
- **Observer visual transition: 12–20 h.** Add a client-only transition record (no server physics session): hold the old client copy, reuse the existing cut/far-half renderer to draw it sliding through the portal, and link it to the new destination copy with the handoff latch and mapped snapshots. Handle same-dimension portals, scaled portals, multiple viewers, disconnect/rejoin and duplicate-copy cleanup.
- **Rider camera and controls: +8–16 h.** The player on the ship still changes dimension with the server ship; hiding that transition for the rider needs a client camera/view hold through the portal and careful input and seat handling.
- **Testing/polish: 4–8 h** for observers, more with riders.

**Total: about 16–28 h (2–3.5 days) for a good observer-only transition; about 28–48 h (3.5–6 days) if riders' camera must stay continuous too.** This buys appearance only.

### What the fallback can never fix

- A ship truly present in both dimensions at once, with real collision, seats, block interaction or Create contraptions on the far half.
- Continuous physics on the far half: standing on it, mining or placing blocks there, pushing entities or terrain, stopping mid-portal, or a ship assembled already spanning the plane.
- Portals mounted on a crossing ship, scaled ships through the transition, and interactions between two ships on opposite sides.
- The server move still jumps the whole ship at one instant (velocity is now carried, but the pose change is still instantaneous). A visual ghost can hide the jump for a viewer, but it can desync under lag, high speed or a slow client, and it can never make the far half real.

## Recommendation for Killian

**Take the fallback route for the server now; do not port Rapier this cycle.**

- The default is already safe: `sessionOnly` stays OFF, the backend stays inactive, and stock Sable whole-ship crossings work.
- Rapier costs **24–40 h minimum** for a basic 26.4.1 port, with JNI and Sable API risk, and does not replace the fallback anyway. It is only worth starting if true far-half physics is a product requirement, and then it should be its own milestone with a real test window.
- The **4–8 h** velocity + arrival fix is done on `port/26.4.1`. If observers complain, the next step is the **16–28 h** observer visual transition; riders' continuous camera costs more (up to 28–48 h total) and still gives no real straddling. The observer visual transition is not done.

Costs at a glance: keep current fallback **0 h**; make one-step arrive smoothly with velocity **4–8 h (done)**; mask the jump for observers **16–28 h (not done)**; mask it for riders **28–48 h**; real Rapier straddle **24–40 h** basic, **35–55 h** full parity.

## Test results (2026-12-24, dedicated server + client, ports 25998/25999)

Test ship `57aad84e-b73e-4c7e-a9c0-6a9e42557daf` crossed overworld -> nether through a portal at `(26,79.5,-35.5)` with player and villager mounted on tracked seats. Body velocity was read before the move and right after arrival (`ipstravelocity`), and positions/riders/ships with `ipstracheck` and `ipstraships`.

- **Slow entry (horizontal target 1 m/s toward -z):** before `linear=(0, -0.548, -0.9955) m/s` (the vertical part is gravity in the test tick); right after arrival horizontal `z=-0.9911 m/s`, speed including fall `1.476 m/s`; 0.25 s later horizontal `z=-0.9734 m/s`, still moving -z. Ship target arrived at `z=-42.2409` (6.74 blocks past the destination portal plane; hull clear of the portal box by about 2.15 blocks); the standard clearance search moved it 1 block along `-z` and found no terrain/portal overlap. Player `vehicle=armor_stand#338`, villager `vehicle=armor_stand#339`; both stayed mounted after the ship settled on the floor.
- **Fast entry (horizontal target 10 m/s toward -z):** before `linear=(0, -0.548, -9.955) m/s`; right after arrival `linear=(0, -1.094, -9.9105) m/s`, speed `9.9707 m/s`, still moving -z. Ship moved from `z=-42.69` to `z=-43.19` in the first sample, then hit the destination floor and stopped after about 0.9 block of travel (test fixture floor; the portal itself did not brake it). Arrival target `z=-42.6903` (7.19 blocks past the plane, same clearance rule). Player `vehicle=armor_stand#340`, villager `vehicle=armor_stand#341`; both stayed mounted after the landing.
- **No lost/duplicate ship:** destination nether had `shipsInLevel=1` with the same UUID; overworld had `shipsInLevel=0`; no second ship appeared.
- **Not done:** observer visual transition was not implemented and not tested. The test ship's vertical fall component comes from the fixture (ship drops ~2 blocks to the nether floor); horizontal speed and direction are the meaningful measured values.

## Open test-harness item

- **W/S key injection is fixed in mcpfabric** (`control.key` / `press_key`, branch `fix/key-injection-2641`): OS events never reach the SDL window since 26.3, so the key is injected through `KeyboardHandler.keyPress` and the SDL keyboard state. Real W drove the train from the overworld through the portal and the controls session followed to entity 639 in the nether; real S drove it back (entity 952). The earlier `iptrain drive` run bypassed the client input path, so this is the first real keyboard-control check of the port.
