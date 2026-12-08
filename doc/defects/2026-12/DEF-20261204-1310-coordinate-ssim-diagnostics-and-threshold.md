# [DEF-20261204-1310] Combined Coordinate Drift Diagnostics and Uncalibrated Coordinate SSIM Threshold

- **Status:** `Resolved`
- **Opened:** 2026-12-03 11:34
- **Closed:** 2026-12-04 13:10
- **Component:** `neodymium-core` (`PlaybookToolReplayer`, `VisualBaselineGateStep`, `AiConfiguration`)
- **Scope:** `Framework` & `Logic`
- **Issue:** GitLab #195
- **Symptom:**
  In Jenkins Build `#317`, two `REPLAY_STRICT` checkout replays failed coordinate visual tile SSIM guards despite Visual RCA confirming both targets were visibly present and unobstructed:
  1. `verla.checkout.tailwind_by_claude.outcome.CheckoutTest.replay()[1]` threw `AssertionError: Coordinate click target drifted in REPLAY_STRICT at (1280, 30): expected a ['CART 1'], but found a ['CART 1'] on the live page` (`317.txt` L47198–L47199).
  2. `verla.checkout.bad.judge.CheckoutTest.replay()[1]` threw `DivergenceException: Coordinate SSIM tile mismatch (score: 0.9428 < 0.95)` on `coord:.products-grid@112,281` (`317.txt` L33129, L33214–L33215).
- **Root Cause:**
  1. `PlaybookToolReplayer.verifyStrictReplayGuards` combined `!matchesRecordedIdentity(liveEl, recordedVector)` and `!matchesCoordinateVisualTile(driver, x, y, recordedVector, null)` in a single `if` block that unconditionally threw the DOM-identity drift message (`expected X, but found Y`). Whenever DOM identity matched and only the 64x64 pixel tile SSIM dipped below `0.95` (e.g., due to Tailwind hover classes `hover:bg-sand-50 hover:text-terracotta-500` on `#cart-btn-anchor`), it masked the SSIM score/threshold and produced contradictory `expected a ['CART 1'], but found a ['CART 1']` errors.
  2. The `0.95` coordinate tile SSIM threshold was duplicated and hardcoded independently across `PlaybookToolReplayer` and `VisualBaselineGateStep` (`executeGate` and `executePostActionCheck`), could not be overridden via `AiConfiguration`, and applied the same strict `0.95` pixel threshold to DOM-identity-verified texted controls as to textless, `<canvas>`, or `<svg>` surfaces where hover tinting or font anti-aliasing naturally yields `~0.94` SSIM.
- **Detection Gap ("What did we miss?"):**
  Existing unit tests in `CoordinateReplayGuardTest` and `VisualBaselineGateStepTest` tested only pure white vs. pure black tiles (`SSIM = 0.0` vs. `1.0`) or DOM-identity checks without `tileSsim`; none tested `REPLAY_STRICT` diagnostics when DOM identity matches while tile SSIM lies in the `0.90–0.95` hover-tint band, nor did they differentiate strong text-backed DOM identity from textless, `<canvas>`, or `<svg>` coordinate targets.
- **Resolution:**
  1. Added `AiConfiguration.getCoordinateSsimMinScore(boolean strongDomIdentityVerified)` backed by `neodymium.ai.coordinate.ssim.minScore` (honoring dynamic/static `SessionData`, thread-local `Neodymium.getData()`, system properties, and configuration files; documented commented-out in `config/ai.properties`), defaulting to `0.90` when strong DOM identity is verified and `0.95` for textless, graphic/canvas/SVG, or unverified targets.
  2. Added `PlaybookToolReplayer.hasVerifiedStrongDomIdentity` (requiring `matchesRecordedIdentity` plus non-blank recorded/live text on non-graphic tags, while allowing decorative child `<svg>` icons inside texted controls such as `<a id="cart-btn-anchor">`) and `evaluateCoordinateVisualTile`, separated DOM identity drift from visual tile SSIM mismatch in `verifyStrictReplayGuards` (reporting actual score, threshold, and `strongDomIdentity` state), and unified `attemptHealing` onto the same evaluator.
  3. Replaced both hardcoded `0.95` thresholds in `VisualBaselineGateStep` with `AiConfiguration.getCoordinateSsimMinScore(...)`, evaluating `hasVerifiedStrongDomIdentity` at `(cropX, cropY)` in `executeGate` and enforcing `getCoordinateSsimMinScore(false)` in `executePostActionCheck`.
- **Safety Net Added:**
  - `CoordinateReplayGuardTest`: validates `hasVerifiedStrongDomIdentity` tag/text rules, distinct `REPLAY_STRICT` error messages for DOM drift vs. tile SSIM mismatch, hover-tinted `~0.93` tile acceptance without healing on verified texted targets, `~0.70` severe mismatch rejection, strict `0.95` enforcement on textless/`<canvas>`/`<svg>` targets, and `neodymium.ai.coordinate.ssim.minScore` overrides.
  - `VisualBaselineGateStepTest`: validates pre-action gate calibration (`0.90` for verified `div ['Add']` vs. `0.95` for textless/`<canvas>`/unverified targets) and `neodymium.ai.coordinate.ssim.minScore` overrides in both `executeGate` and `executePostActionCheck`.
  - `AiConfigurationTest`: validates dual defaults (`0.90`/`0.95`), override precedence, boundary values (`0.0`/`1.0`), and invalid/out-of-range fallback behavior.
