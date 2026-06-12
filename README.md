# 🤖 CompanionBot v2.0 — Baritone-Style Player Controller for Fabric 1.21

> **Complete rewrite!** v2.0 now works like Baritone — it controls **YOUR character** directly instead of spawning a broken bot entity. Works in both singleplayer and multiplayer.

## What It Does

CompanionBot takes over your character's movement (WASD + camera) to automate tasks:

- **⛏️ Mining** — `/bot mine diamond 100` and it mines 100 diamonds for you
- **⚔️ PvP** — Circle strafing, crit timing, auto-weapon selection, retreat
- **🏃 Parkour** — Sprint-jump 2-4 block gaps, neo jumps, water bucket clutch
- **🚶 Follow** — Follow the nearest player with smart pathfinding
- **🗺️ Navigation** — Go to any coordinates with A* pathfinding

## How It Works (Like Baritone)

Instead of spawning a new entity, CompanionBot:

1. **Intercepts your keyboard input** via a mixin into `KeyboardInput`
2. **Replaces WASD/jump/sneak** with AI-calculated inputs
3. **Controls your camera** (yaw/pitch) for precise movement
4. **Runs A\* pathfinding** on a separate thread for smooth navigation

When you type `/bot stop`, full control returns to you instantly.

## Install

1. Install [Fabric Loader 0.15+](https://fabricmc.net/use/) for Minecraft 1.21
2. Download [Fabric API](https://modrinth.com/mod/fabric-api/version/0.100.0+1.21)
3. Download the latest `companion-bot-*.jar` from [Releases](../../releases)
4. Put both `.jar` files in `.minecraft/mods/`
5. Launch Minecraft with the Fabric 1.21 profile
6. Type `/bot help` in-game

## Commands

| Command | Description |
|---------|-------------|
| `/bot mine <ore> [count]` | Mine an ore type (see list below) |
| `/bot pvp` | Enter PvP mode (auto-target + strafe + crit) |
| `/bot parkour` | Enter parkour mode (auto-detect gaps + clutch) |
| `/bot follow` | Follow the nearest player |
| `/bot goto <x> <y> <z>` | Navigate to coordinates |
| `/bot come` | Come to your current position |
| `/bot stop` | Stop all tasks and regain control |
| `/bot emergency` | Emergency stop (instant halt) |
| `/bot status` | Show current AI status |
| `/bot help` | Show all commands |

### Ore Types
`diamond` · `iron` · `gold` · `coal` · `copper` · `lapis` · `redstone` · `emerald` · `netherite` · `quartz` · `nether_gold`

### Quick Start
```
/bot mine diamond 64    → Mines 64 diamonds
/bot pvp                → Fights nearby mobs/players
/bot parkour            → Auto-parkour across gaps
/bot goto 100 64 -200   → Walks to coordinates
/bot come               → Walks to your position
/bot stop               → Stop everything, regain control
```

## Features

### A* Pathfinding
- Full A* implementation with configurable heuristics
- Movement cost model: walking, jumping, sprinting, block breaking/placing, falling
- Async pathfinding on a separate thread (no lag)
- Partial path support — if no complete path exists, returns the best partial path
- Stuck detection and automatic re-pathing

### Parkour Engine
- **2-block gaps**: Easy sprint-jump
- **3-block gaps**: Requires sprint momentum
- **4-block gaps**: Requires perfect sprint momentum (max vanilla distance)
- **Elevated jumps**: Jump to higher platforms across gaps
- **Neo jumps**: Jump at the last tick for maximum distance
- **Water bucket clutch**: Auto-place water when falling too far

### PvP Combat Engine
- **Target acquisition**: Prioritizes hostile mobs, then other players
- **Circle strafing**: Alternates left/right strafe with direction changes
- **Crit timing**: Jumps before attacking for critical hits
- **Weapon selection**: Auto-equips the best weapon from hotbar
- **Auto-eat**: Eats food when hunger drops below 10
- **Retreat**: Falls back when health drops below 5 HP

### Mining Engine
- **Ore scanning**: Searches loaded chunks for target ores
- **Strip mining**: Automatically starts strip mining when no ore found nearby
- **Vein following**: Stays in the area after finding ore
- **Tool selection**: Auto-equips the best mining tool
- **Inventory management**: Stops when inventory is full

## Architecture

```
Your Character
    ↓ controlled by
InputController (overrides WASD + camera via mixin)
    ↓ driven by
BotBrain (state machine, task queue)
    ↓ delegates to
├── PathExecutor (follows A* path, sets movement inputs)
├── MiningEngine (ore scanning, strip mining, vein following)
├── CombatEngine (circle strafe, crits, retreat)
├── ParkourEngine (sprint-jumps, clutch)
└── FollowEngine (follow player, obstacle avoidance)
```

## Project Structure

```
src/main/java/net/companionbot/
├── CompanionBotMod.java           # Mod initializer
├── CompanionBotClient.java        # Client initializer + event hooks
├── controller/
│   ├── InputState.java            # AI input state (forward/back/jump/sneak/etc.)
│   ├── PlayerController.java      # High-level player control API
│   └── InputOverride.java         # Manages input override toggle
├── ai/
│   ├── BotBrain.java              # Central AI state machine
│   └── TaskType.java              # Task types enum
├── command/
│   └── BotCommandManager.java     # /bot client commands
├── engine/
│   ├── PathExecutor.java          # Executes A* paths via PlayerController
│   ├── MiningEngine.java          # Ore mining + strip mining
│   ├── CombatEngine.java          # PvP with strafing + crits
│   ├── ParkourEngine.java         # Sprint-jumps + water bucket clutch
│   └── FollowEngine.java          # Follow player logic
├── pathfinding/
│   ├── PathFinder.java            # A* pathfinding engine
│   ├── MovementHelper.java        # Movement generator
│   ├── MovementCost.java          # Cost constants
│   ├── MovementOption.java        # Single move data
│   ├── MovementType.java          # Movement type enum
│   └── Path.java                  # Path data structure
└── mixin/
    ├── KeyboardInputMixin.java    # Override keyboard input
    └── ClientPlayerEntityMixin.java # AI tick injection
```

## Build from Source

```bash
git clone https://github.com/billykimm/companion-bot.git
cd companion-bot
./gradlew build
# Output: build/libs/companion-bot-2.0.0.jar
```

Requires JDK 21+.

## License

MIT
