# Companion Bot Mod — Build Guide (WSL)

## Prerequisites

You need **WSL2** with a Debian/Ubuntu distro. Open your WSL terminal:

```bash
# 1. Install JDK 21 (required for Fabric 1.21)
sudo apt update
sudo apt install openjdk-21-jdk-headless -y

# Verify
java -version
# Should show: openjdk version "21.x.x"
javac -version
# Should show: javac 21.x.x
```

## Build Steps

```bash
# 2. Navigate to the mod project (adjust path to where you extracted it)
cd ~/companion-bot-mod

# 3. Make gradlew executable
chmod +x gradlew

# 4. Build the mod (first run downloads Gradle + Fabric deps — takes 2-5 min)
./gradlew build

# 5. The compiled .jar will be at:
ls -la build/libs/
# You'll see: companion-bot-1.0.0.jar
```

## Install in Minecraft

```bash
# 6. Copy the jar to your Windows mods folder
# Your Windows filesystem is mounted under /mnt/c/ in WSL
cp build/libs/companion-bot-1.0.0.jar /mnt/c/Users/YOUR_USERNAME/AppData/Roaming/.minecraft/mods/
```

Or find it in Windows Explorer:
1. Press `Win + R`, type `%appdata%\.minecraft\mods`
2. Copy `companion-bot-1.0.0.jar` into that folder

## Required Mod (Dependency)

You also need **Fabric API** installed:
1. Download from: https://modrinth.com/mod/fabric-api/version/0.100.0+1.21
2. Put the Fabric API `.jar` in the same `mods/` folder

## Launch

1. Open Minecraft Launcher
2. Select your **Fabric 1.21** profile
3. Hit Play
4. In-game, type: `/bot spawn`

## Troubleshooting

**"Toolchain does not provide JAVA_COMPILER"**
→ You installed the JRE, not the JDK. Fix:
```bash
sudo apt install openjdk-21-jdk-headless
```

**"Permission denied: ./gradlew"**
→ Fix: `chmod +x gradlew`

**"Could not resolve dependencies"**
→ First build downloads everything. If it fails, check internet and retry:
```bash
./gradlew build --refresh-dependencies
```

**Build succeeds but mod doesn't load**
→ Make sure both jars are in `mods/`:
- `companion-bot-1.0.0.jar` (your mod)
- `fabric-api-0.100.0+1.21.jar` (dependency)

**Want to test in dev environment instead?**
```bash
./gradlew runClient
# This launches Minecraft from the dev environment with your mod loaded
# No manual jar copying needed
```

## Quick One-Liner Build (if you already have JDK 21)

```bash
cd ~/companion-bot-mod && chmod +x gradlew && ./gradlew build && echo "✅ Built! JAR at: build/libs/"
```
