package io.github.whosthatdeveloper.pebblepost.neoforge;

import io.github.whosthatdeveloper.pebblepost.PebblePost;
import io.github.whosthatdeveloper.pebblepost.command.PostCommand;
import io.github.whosthatdeveloper.pebblepost.config.PostConfig;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Platforms;
import io.github.whosthatdeveloper.pebblepost.post.PostOffice;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The NeoForge side: works with Pixelmon or Cobblemon, and prefers Pixelmon if both are installed. */
@Mod(PebblePost.MOD_ID)
public class PebblePostNeoForge {

    public PebblePostNeoForge(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, PostConfig.SPEC);
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(PebblePostNeoForge::detect));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> PostCommand.register(event.getDispatcher()));
        // Started, not starting: the Pokémon mods' storage is only ready once the server is up.
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> PostOffice.start(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> PostOffice.stop());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            PostOffice office = PostOffice.get();
            if (office != null) {
                office.tick();
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            PostOffice office = PostOffice.get();
            if (office != null && event.getEntity() instanceof ServerPlayer player) {
                office.playerJoined(player);
            }
        });
    }

    /** The platform classes are loaded by name, only once their mod is known to be there. */
    private static void detect() {
        Platform platform = null;
        try {
            if (ModList.get().isLoaded("pixelmon")) {
                platform = create("io.github.whosthatdeveloper.pebblepost.pixelmon.PixelmonPlatform");
            } else if (ModList.get().isLoaded("cobblemon")) {
                platform = create("io.github.whosthatdeveloper.pebblepost.cobblemon.CobblemonPlatform");
            }
        } catch (ReflectiveOperationException | LinkageError e) {
            PebblePost.LOGGER.error("Could not start the Pokémon platform; Pebble Post will do nothing", e);
        }
        Platforms.set(platform);
    }

    private static Platform create(String className) throws ReflectiveOperationException {
        return (Platform) Class.forName(className).getDeclaredConstructor().newInstance();
    }
}
