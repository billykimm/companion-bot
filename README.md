# 🤖 Companion Bot

**A Baritone-like Minecraft bot companion mod with parkour & PvP — Fabric 1.21**

Spawns a second character in your world that you command via chat. It pathfinds like Baritone, does parkour, fights mobs/players, and mines resources for you.

---

## 🎮 Commands

| Command | What It Does |
|---------|-------------|
| `/bot spawn` | Spawn your companion bot |
| `/bot mine diamond 100` | Mine 100 diamonds (auto strip-mines if no ore visible) |
| `/bot mine iron 64` | Mine 64 iron ore |
| `/bot pvp` | Attack nearest hostile mob/player |
| `/bot pvp Steve` | Attack a specific player |
| `/bot parkour` | Toggle parkour mode (sprint-jumps, 4-block gaps) |
| `/bot follow` | Bot follows you around |
| `/bot come` | Pathfind to your current position |
| `/bot goto 100 -59 200` | Go to specific coordinates |
| `/bot stop` | Stop all tasks |
| `/bot status` | Show bot's current task, health, position |
| `/bot inv` | Show bot inventory |
| `/bot despawn` | Remove the bot |

You can also **right-click** the bot to toggle follow mode.

---

## ⚡ Features

### 🧭 Pathfinding (Baritone-style)
- **A\*** pathfinding engine running on a separate thread (no lag)
- Full movement cost model: walking, jumping, sprinting, block breaking, block placing, ladders, water, falling
- Async path calculation with budget limits
- Automatic re-pathing if the bot gets knocked off course
- Handles unloaded chunks, lava avoidance, fall damage avoidance

### 🏃 Parkour
- **2-block gap** sprint-jumps (easy)
- **3-block gap** sprint-jumps (requires momentum)
- **4-block gap** sprint-jumps (requires perfect sprint timing)
- Elevated parkour jumps (across gap + up 1 block)
- Momentum tracking system (need ~10 sprint ticks for max distance)
- Water bucket clutch (prevent fall damage)

### ⚔️ PvP
- Auto target acquisition (nearest hostile player/mob)
- **Circle strafing** (makes the bot hard to hit)
- Critical hit timing (falling attacks deal extra damage)
- Best weapon selection from inventory
- Knockback sprint bonus
- Low-health **retreat** behavior
- Target switching when current target dies

### ⛏️ Mining
- Ore scanning within 64-block range
- **Strip mining** at optimal Y-levels when no surface ore found
- Vein following (mine connected ore deposits)
- Inventory management (returns to owner when full)
- Auto-deposit items near owner
- Supports all vanilla ores: diamond, iron, gold, emerald, lapis, redstone, coal, copper, netherite, ancient debris, quartz

### 📦 Inventory
- 36-slot main inventory + 4 armor slots + offhand
- Smart tool selection (picks best pickaxe for mining)
- Smart weapon selection (picks best sword/axe for PvP)
- Food detection
- Armor auto-equip

---

## 📥 Installation

### Requirements
- Minecraft **1.21**
- **Fabric Loader** 0.15+
- **Fabric API** 0.100+

### Steps

1. **Install Fabric Loader** from [fabricmc.net](https://fabricmc.net/use/)
2. **Download Fabric API** from [Modrinth](https://modrinth.com/mod/fabric-api/version/0.100.0+1.21)
3. **Download the latest Companion Bot release** from [Releases](https://github.com/billykimm/companion-bot/releases)
4. Put both `.jar` files in your `.minecraft/mods/` folder
5. Launch Minecraft with the Fabric 1.21 profile
6. Join a world and type `/bot spawn`

---

## 🔨 Build From Source

### Prerequisites
- **JDK 21** (not just JRE — you need the compiler)
- Git

### WSL / Linux

```bash
# Install JDK 21
sudo apt update && sudo apt install openjdk-21-jdk-headless -y

# Clone the repo
git clone https://github.com/billykimm/companion-bot.git
cd companion-bot

# Build the mod
chmod +x gradlew
./gradlew build

# The .jar is at:
ls build/libs/companion-bot-1.0.0.jar
```

### Windows (PowerShell)

```powershell
# Install JDK 21 from https://adoptium.net/
# Then:
git clone https://github.com/billykimm/companion-bot.git
cd companion-bot
.\gradlew.bat build
```

### Dev Environment (test without copying jars)

```bash
./gradlew runClient
# Opens Minecraft with the mod loaded — no manual install needed
```

---

## 🏗️ Project Structure

```
src/main/java/net/companionbot/
├── CompanionBotMod.java          # Mod entry point
├── CompanionBotClient.java       # Client renderer setup
├── entity/
│   ├── BotEntity.java            # The bot mob entity
│   ├── BotEntityRenderer.java    # Renders bot as player model
│   └── BotInventory.java         # 41-slot inventory system
├── command/
│   └── BotCommandManager.java    # All /bot commands
├── pathfinding/
│   ├── PathFinder.java           # A* pathfinding engine
│   ├── MovementHelper.java       # Movement cost model
│   ├── PathExecutor.java         # Executes path step-by-step
│   ├── MovementCost.java         # All tick-based costs
│   ├── MovementType.java         # Walk, Parkour, Bridge, etc.
│   ├── MovementOption.java       # Single move data
│   └── Path.java                 # Path data structure
├── parkour/
│   └── ParkourEngine.java        # Sprint-jumps, momentum, clutch
├── pvp/
│   └── CombatEngine.java         # Strafing, crits, retreat
├── mining/
│   └── MiningEngine.java         # Ore finding, strip mining
├── ai/
│   ├── BotBrain.java             # Central state machine
│   ├── BotManager.java           # One bot per player
│   └── TaskType.java             # IDLE, FOLLOW, MINE, PVP, etc.
└── mixin/
    └── ClientPlayNetworkHandlerMixin.java
```

---

## 🗺️ How It Works

```
/bot mine diamond 100
         │
         ▼
    ┌─────────┐
    │ BotBrain │  ← State machine, decides what to do
    └────┬────┘
         │
    ┌────▼──────────┐
    │ MiningEngine  │  ← Finds diamond ore, tracks count
    └────┬──────────┘
         │
    ┌────▼──────────┐
    │  PathFinder   │  ← A* calculates route to ore (async thread)
    └────┬──────────┘
         │
    ┌────▼──────────┐
    │ PathExecutor  │  ← Walks the bot there, tick by tick
    └────┬──────────┘
         │
    ┌────▼──────────┐
    │ ParkourEngine │  ← Handles sprint-jumps if gaps in the way
    └────┬──────────┘
         │
    ┌────▼──────────┐
    │ Mine the ore  │  ← Break block, collect drops
    └────┬──────────┘
         │
         ▼
    Repeat until 100 diamonds ✓
```

---

## ⚠️ Warnings

- This is a **work in progress** — some features are scaffolded and need refinement
- PvP combat is simplified — needs real attack timing and hit registration
- Mining block-breaking animation isn't synced to clients yet
- Bot skin texture is a placeholder — add your own at `assets/companion-bot/textures/entity/bot.png`
- Only works in **singleplayer** or servers where you have op (commands need permission level 0+)

---

## 📜 License

MIT — do whatever you want with it.

---

Made with 🤖 by [billykimm](https://github.com/billykimm)
