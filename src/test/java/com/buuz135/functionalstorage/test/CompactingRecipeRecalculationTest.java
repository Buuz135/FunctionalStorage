package com.buuz135.functionalstorage.test;

import com.buuz135.functionalstorage.block.tile.CompactingDrawerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.neoforged.testframework.annotation.ForEachTest;
import net.neoforged.testframework.annotation.TestHolder;
import net.neoforged.testframework.gametest.EmptyTemplate;
import net.neoforged.testframework.gametest.GameTest;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

// The group will ensure a singular batch as to not interfere with other tests since we cause a reload
@ForEachTest(groups = "compacting_recipe_recalculation")
public class CompactingRecipeRecalculationTest {
    @EmptyTemplate
    @GameTest(timeoutTicks = 20 * 30) // 30 seconds to timeout because reloading can take a bit of time
    @TestHolder(description = "Compacting drawers recalculate their arrangement when recipes are updated")
    static void compactingDrawerRecalculatesArrangement(FSTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setCompactingDrawer(pos);
        helper.insertAll(pos, Items.IRON_NUGGET.getDefaultInstance(), Direction.UP);

        var drawer = helper.getBlockEntity(pos, CompactingDrawerTile.class);

        var server = helper.getLevel().getServer();
        AtomicLong lastUpdated = new AtomicLong();
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> lastUpdated.set(drawer.lastRecipeCheckTime))
                .thenMap(() -> server.reloadResources(server.getPackRepository().getSelectedIds()))
                .thenWaitUntil(CompletableFuture::isDone)
                .thenIdle(10)
                .thenExecute(() -> helper.assertTrue(drawer.lastRecipeCheckTime > lastUpdated.get(), "Compacting drawer did not recalculate arrangement after recipe update"))
                .thenSucceed();
    }
}
