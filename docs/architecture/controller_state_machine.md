# ApexDrive Controller Button & Input State-Machine Specification

**Status:** Authoritative Specification (Pre-Implementation Contract)  
**Scope:** All physical-style controls, buttons, paddles, pedals, and safety transitions in `ApexDrive Mobile` and `ApexDrive Protocol`.

---

## 1. Architectural Rule: Pure Deterministic Reducer + Single Source of Truth

All secondary controls and button states MUST be governed by a pure, deterministic state reducer (`ControllerStateMachine.reduce(currentState, event)`). UI composables MUST NOT mutate independent boolean flags ad-hoc; they dispatch typed `ControllerEvent` actions.

### State Invariants (Must Hold After Every Transition)
1. **Turn Indicator Mutual Exclusion Invariant**:  
   $$\neg(\text{turnIndicatorLeft} \land \text{turnIndicatorRight})$$  
   Both left and right turn indicators can **never** be `true` simultaneously.
2. **Gear Exclusivity Invariant**:  
   Exactly one of `{PARK, REVERSE, NEUTRAL, DRIVE}` is active at any instant.
3. **Momentary Non-Latching Invariant**:  
   All momentary controls (`DPadDirection`, `hornActive`, `paddleMinusActive`, `paddlePlusActive`, and analog `accelerator`/`brake` under default momentary policy) MUST immediately revert to their idle/zero state upon finger release, pointer cancellation, or `LifecyclePause`.

---

## 2. State Machines by Component

### 2.1 Turn Indicator FSM (`TurnIndicatorState`)
```mermaid
stateDiagram-v2
    [*] --> OFF
    OFF --> LEFT : ToggleLeft
    OFF --> RIGHT : ToggleRight
    LEFT --> OFF : ToggleLeft / ResetAll / Disconnect
    LEFT --> RIGHT : ToggleRight (auto-clears LEFT)
    RIGHT --> OFF : ToggleRight / ResetAll / Disconnect
    RIGHT --> LEFT : ToggleLeft (auto-clears RIGHT)
```

| Current State | Event | Next State | Derived `turnIndicatorLeft` | Derived `turnIndicatorRight` |
|---|---|---|---|---|
| `OFF` | `ToggleLeftIndicator` | `LEFT` | `true` | `false` |
| `RIGHT` | `ToggleLeftIndicator` | `LEFT` | `true` | `false` |
| `LEFT` | `ToggleLeftIndicator` | `OFF` | `false` | `false` |
| `OFF` | `ToggleRightIndicator` | `RIGHT` | `false` | `true` |
| `LEFT` | `ToggleRightIndicator` | `RIGHT` | `false` | `true` |
| `RIGHT` | `ToggleRightIndicator` | `OFF` | `false` | `false` |
| *any* | `LifecyclePause` / `ResetSafe` | `OFF` | `false` | `false` |

> **Protocol Mapping**: `aux` bit `2` (`0x04`) = `turnIndicator == LEFT`; `aux` bit `3` (`0x08`) = `turnIndicator == RIGHT`.

---

### 2.2 Gear Selector & Paddle Shifter FSM (`GearPosition`)
```mermaid
stateDiagram-v2
    [*] --> PARK
    PARK --> REVERSE : PaddlePlus / Select(R)
    REVERSE --> NEUTRAL : PaddlePlus / Select(N)
    NEUTRAL --> DRIVE : PaddlePlus / Select(D)
    DRIVE --> NEUTRAL : PaddleMinus / Select(N)
    NEUTRAL --> REVERSE : PaddleMinus / Select(R)
    REVERSE --> PARK : PaddleMinus / Select(P)
```

- **Direct Selection (`SelectGear(target)`)**: Sets `gear = target` (`P`, `R`, `N`, `D`).
- **Left Paddle (`-` / `PressPaddleMinus`)**:
  - Sets `paddleMinusActive = true` while held (released on `ReleasePaddleMinus` / `Cancel`).
  - Transitions gear one step down (`D -> N -> R -> P`; stays `P` if already at `P`).
- **Right Paddle (`+` / `PressPaddlePlus`)**:
  - Sets `paddlePlusActive = true` while held (released on `ReleasePaddlePlus` / `Cancel`).
  - Transitions gear one step up (`P -> R -> N -> D`; stays `D` if already at `D`).
- **Protocol Mapping**: `gear` byte (`0=P, 1=R, 2=N, 3=D`), `flags` bit `4` (`0x10`) = `paddleMinusActive`, `flags` bit `5` (`0x20`) = `paddlePlusActive`.

---

### 2.3 E-Brake / Handbrake FSM (`eBrakeEngaged`)
- **States**: `RELEASED` (`false`, Green LED `#00E676`, lever resting flat), `ENGAGED` (`true`, Red LED `#FF3D00`, lever pulled upward).
- **Default Initial State**: `RELEASED` (`false`), matching reference dashboard rest state.
- **Transitions**: `ToggleEBrake` flips `RELEASED <-> ENGAGED`.
- **Protocol Mapping**: `flags` bit `0` (`0x01`).

---

### 2.4 Momentary D-Pad FSM (`DPadDirection`)
- **States**: `NONE`, `UP`, `DOWN`, `LEFT`, `RIGHT`.
- **Transitions**:
  - `PressDPad(dir)` $\rightarrow$ `dir`
  - `ReleaseDPad` / `CancelAllMomentary` / `LifecyclePause` $\rightarrow$ `NONE`
- **Protocol Mapping**: `dPad` byte (`0=NONE, 1=UP, 2=DOWN, 3=LEFT, 4=RIGHT`).

---

### 2.5 Momentary Horn FSM (`hornActive`)
- **States**: `false` (idle), `true` (active).
- **Transitions**:
  - `PressHorn` $\rightarrow$ `true`
  - `ReleaseHorn` / `CancelAllMomentary` / `LifecyclePause` $\rightarrow$ `false`
- **Protocol Mapping**: `aux` bit `4` (`0x10`).

---

### 2.6 Auxiliary Toggle Switches (2×2 Lower-Left Matrix)
All four switches in the 2×2 auxiliary cluster operate as independent latching toggles with top amber indicator LEDs:
1. **Headlights (`headlightsOn`)**: `ToggleHeadlights` flips `false <-> true`. (`aux` bit `0`, `0x01`)
2. **Camera (`cameraViewToggle`)**: `ToggleCamera` flips `false <-> true`. (`aux` bit `1`, `0x02`)
3. **Front Differential Lock (`frontDiffLock`)**: `ToggleFrontDiffLock` flips `false <-> true`. (`aux` bit `5`, `0x20`)
4. **Rear Differential Lock (`rearDiffLock`)**: `ToggleRearDiffLock` flips `false <-> true`. (`aux` bit `6`, `0x40`)

---

### 2.7 Continuous Analog Controls & Lifecycle Safety
- **Brake (`brake` $\in [0.0, 1.0]$)** & **Accelerator (`accelerator` $\in [0.0, 1.0]$)**:
  - Independent pointer tracking via `PointerId`.
  - Release/cancel sets `rawTravel = 0.0f` and `effectiveValue = 0.0f`.
- **Steering (`steering` $\in [-1.0, +1.0]$)** & **Trim/Center Reset**:
  - `CalibrateCentre` captures current quaternion $q_0$ and resets output to `0.0f`.
  - `LifecyclePause` immediately releases all momentary inputs, clears turn indicators to `OFF` (or preserves safe neutral state), zeroes pedals to `0.0f`, zeroes steering, and dispatches a neutral UDP frame to the Mac companion.
