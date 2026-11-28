package com.buuz135.functionalstorage.world;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.common.util.NeoForgeExtraCodecs;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Used to track positions of all compacting drawers in the world, so that their arrangement can be recalculated
 * when recipes are updated.
 */
public class CompactingDrawerTracker extends SavedData {
    public static final SavedDataType<CompactingDrawerTracker> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("functionalstorage", "compacting_drawer_tracker"),
            _ -> new CompactingDrawerTracker(new HashSet<>()),
            _ -> NeoForgeExtraCodecs.setOf(BlockPos.CODEC).xmap(
                    CompactingDrawerTracker::new,
                    data -> data.positions));

    private final Set<BlockPos> positions;

    public CompactingDrawerTracker(Collection<BlockPos> positions) {
        this.positions = new HashSet<>(positions);
    }

    public void addPosition(BlockPos pos) {
        if (this.positions.add(pos)) {
            this.setDirty();
        }
    }

    public void removePosition(BlockPos pos) {
        if (this.positions.remove(pos)) {
            this.setDirty();
        }
    }

    public static CompactingDrawerTracker getInstance(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public static void recipesUpdated(MinecraftServer server) {
        server.getAllLevels().forEach(level -> {
            var tracker = level.getDataStorage().get(TYPE);
            if (tracker == null) return;
            for (BlockPos position : new HashSet<>(tracker.positions)) { // Copy the set because we modify it during the iteration
                if (level.getBlockEntity(position) instanceof ReloadListener tile) {
                    // Queue recipe recalculation in the next tick
                    tile.afterReload();
                } else {
                    // Remove the position from the tracker if there is no longer a compacting drawer at that position
                    tracker.removePosition(position);
                }
            }
        });
    }

    public interface ReloadListener {
        void afterReload();
    }
}
