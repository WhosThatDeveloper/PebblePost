package io.github.whosthatdeveloper.pebblepost.fabric;

import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import io.github.whosthatdeveloper.pebblepost.PebblePost;
import io.github.whosthatdeveloper.pebblepost.cobblemon.CobblemonPlatform;
import io.github.whosthatdeveloper.pebblepost.command.PostCommand;
import io.github.whosthatdeveloper.pebblepost.config.PostConfig;
import io.github.whosthatdeveloper.pebblepost.platform.Platforms;
import io.github.whosthatdeveloper.pebblepost.post.PostOffice;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.neoforged.fml.config.ModConfig;

/** The Fabric side: Cobblemon only, as Pixelmon is a NeoForge mod. */
public class PebblePostFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        // The same config file, format and live reload as on NeoForge, through Forge Config API Port (bundled).
        NeoForgeConfigRegistry.INSTANCE.register(PebblePost.MOD_ID, ModConfig.Type.COMMON, PostConfig.SPEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> PostCommand.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(PostOffice::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> PostOffice.stop());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            PostOffice office = PostOffice.get();
            if (office != null) {
                office.tick();
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            PostOffice office = PostOffice.get();
            if (office != null) {
                office.playerJoined(handler.getPlayer());
            }
        });
        // fabric.mod.json requires Cobblemon, but check anyway so a missing one is a log line rather than a crash.
        Platforms.set(FabricLoader.getInstance().isModLoaded("cobblemon") ? new CobblemonPlatform() : null);
    }
}
