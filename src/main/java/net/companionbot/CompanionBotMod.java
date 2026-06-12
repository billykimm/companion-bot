package net.companionbot;

import net.fabricmc.api.ModInitializer;

/**
 * CompanionBot — Mod initializer.
 * Since this is a client-side mod (like Baritone), the server-side
 * initializer is minimal. All actual logic runs on the client.
 */
public class CompanionBotMod implements ModInitializer {

    public static final String MOD_ID = "companion-bot";
    public static final String MOD_VERSION = "2.0.0";

    @Override
    public void onInitialize() {
        System.out.println("[CompanionBot] v" + MOD_VERSION + " loaded — Baritone-style player controller");
    }
}
