package io.github.whosthatdeveloper.pebblepost.pixelmon;

import com.pixelmonmod.pixelmon.api.storage.PlayerPartyStorage;
import com.pixelmonmod.pixelmon.api.storage.StorageProxy;
import com.pixelmonmod.pixelmon.battles.BattleRegistry;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Pixelmon. Loaded by name only when Pixelmon is installed, so nothing else refers to Pixelmon's classes. */
public final class PixelmonPlatform implements Platform {

    private volatile String version;

    public PixelmonPlatform() {
    }

    @Override
    public String id() {
        return PixelmonConverter.PLATFORM;
    }

    @Override
    public String name() {
        return "Pixelmon";
    }

    @Override
    public String version() {
        String known = version;
        if (known == null) {
            known = ModList.get().getModContainerById("pixelmon")
                    .map(container -> container.getModInfo().getVersion().toString())
                    .orElse("unknown");
            version = known;
        }
        return known;
    }

    @Override
    public Store store(ServerPlayer player) {
        PixelmonStore store = PixelmonStore.load(player.server, player.getUUID());
        if (store == null) {
            throw new IllegalStateException("Pixelmon couldn't load the storage of " + player.getGameProfile().getName());
        }
        return store;
    }

    @Override
    @Nullable
    public Store store(MinecraftServer server, UUID player) {
        return PixelmonStore.load(server, player);
    }

    @Override
    public java.util.List<UUID> storedOwners(MinecraftServer server) {
        // Pixelmon's default file storage: world/playerdata/pokemon/<uuid>.pk (party) and <uuid>.comp (PC).
        java.nio.file.Path folder = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve("pokemon");
        java.util.LinkedHashSet<UUID> out = new java.util.LinkedHashSet<>(Platform.ownersIn(folder, ".pk"));
        out.addAll(Platform.ownersIn(folder, ".comp"));
        return new java.util.ArrayList<>(out);
    }

    @Override
    public boolean partyLocked(ServerPlayer player) {
        PlayerPartyStorage party = StorageProxy.getStorageManager().getParty(player.getUUID()).getNow(null);
        return party == null || party.inTemporaryMode();
    }

    @Override
    public boolean inBattle(ServerPlayer player) {
        return BattleRegistry.getBattle(player) != null;
    }

    @Override
    public MonData export(Mon mon, Report report) {
        return PixelmonConverter.export(PixelmonConverter.unwrap(mon), version(), report);
    }

    @Override
    public Mon build(MonData data, MinecraftServer server, Report report) throws Refusal {
        return new PixelmonMon(PixelmonConverter.build(data, server, report));
    }
}
