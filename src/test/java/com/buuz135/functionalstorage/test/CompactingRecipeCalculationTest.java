package com.buuz135.functionalstorage.test;

import com.buuz135.functionalstorage.block.tile.CompactingDrawerTile;
import com.buuz135.functionalstorage.recipe.CustomCompactingRecipe;
import com.buuz135.functionalstorage.util.StorageTransferUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.testframework.DynamicTest;
import net.neoforged.testframework.annotation.ForEachTest;
import net.neoforged.testframework.annotation.TestHolder;
import net.neoforged.testframework.gametest.EmptyTemplate;
import net.neoforged.testframework.gametest.GameTest;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

@ForEachTest(idPrefix = "compacting_recipe_calculation_")
public class CompactingRecipeCalculationTest {
    @EmptyTemplate
    @GameTest(
            timeoutTicks = 20 * 30, // 30 seconds to timeout because reloading can take a bit of time
            batch = "compacting_recipe_calculation_reload" // Unique batch as to not interfere with other tests since we cause a reload
    )
    @TestHolder(description = "Compacting drawers recalculate their arrangement when recipes are updated")
    static void reloadCausesRecalculation(FSTestHelper helper) {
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

    @GameTest
    @EmptyTemplate
    @TestHolder(description = "Tests whether compacting drawers calculte the recipe chain correctly and take slot positioning into account")
    static void testCompactingCalculation(DynamicTest test) {
        var item1 = test.registrationHelper().items().registerSimpleItem("compact_1");
        var item2 = test.registrationHelper().items().registerSimpleItem("compact_2");
        var item3 = test.registrationHelper().items().registerSimpleItem("compact_3");
        var item4 = test.registrationHelper().items().registerSimpleItem("compact_4");
        var item5 = test.registrationHelper().items().registerSimpleItem("compact_5");
        test.registrationHelper().addClientProvider(s -> s.createProvider((output, lookupProvider) -> new RecipeProvider.Runner(output, lookupProvider) {
            @Override
            public String getName() {
                return "compacting util test recipes";
            }

            @Override
            protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
                return new RecipeProvider(registries, output) {
                    @Override
                    protected void buildRecipes() {
                        compact(item1, item2, 2);
                        compact(item2, item3, 3);
                        compact(item3, item4, 4);
                        compact(item4, item5, 5);
                    }

                    public void compact(Holder<Item> from, Holder<Item> to, int count) {
                        new CustomCompactingRecipe(new ItemStackTemplate(from.value(), count), new ItemStackTemplate(to.value()))
                                .save(output);
                    }
                };
            }
        }));

        test.onGameTest(FSTestHelper.class, helper -> {
            var pos = new BlockPos(1, 1, 1);
            helper.setCompactingDrawer(pos);
            var cap = helper.requireCapability(Capabilities.Item.BLOCK, pos, Direction.UP);

            // item1 in slot zero should cause item2 and item3 (higher tiers only... not as if there are any lower ones)
            StorageTransferUtil.insert(cap, 0, ItemResource.of(item1.asItem()), 69, true);
            helper.assertResource(cap, 0, item1, 69);
            helper.assertResource(cap, 1, item2, 69 / 2);
            helper.assertResource(cap, 2, item3, 69 / (2 * 3));

            // item1 in slot one should cause item2 only (no lower tier exists)
            helper.clear(cap);
            StorageTransferUtil.insert(cap, 1, ItemResource.of(item1.asItem()), 100, true);
            helper.assertResource(cap, 0, Items.AIR, 0);
            helper.assertResource(cap, 1, item1, 100);
            helper.assertResource(cap, 2, item2, 100 / 2);

            // This should reidstribute the items based on item2 in slot 1 with item1 as lower and item3 as higher
            helper.getBlockEntity(pos, CompactingDrawerTile.class).getHandler().recalculate(item2.toStack(), 1);
            helper.assertResource(cap, 0, item1, 100);
            helper.assertResource(cap, 1, item2, 100 / 2);
            helper.assertResource(cap, 2, item3, 100 / (2 * 3));

            // item3 in slot one should cause item4 as higher and item2 as lower
            helper.clear(cap);
            StorageTransferUtil.insert(cap, 1, ItemResource.of(item3.asItem()), 78, true);
            helper.assertResource(cap, 0, item2, 78 * 3);
            helper.assertResource(cap, 1, item3, 78);
            helper.assertResource(cap, 2, item4, 78 / 4);

            // item5 in slot one can only cause item4 as lower
            helper.clear(cap);
            StorageTransferUtil.insert(cap, 1, ItemResource.of(item5.asItem()), 50, true);
            helper.assertResource(cap, 0, item4, 50 * 5);
            helper.assertResource(cap, 1, item5, 50);
            helper.assertResource(cap, 3, Items.AIR, 0);

            // This should reidstribute the items based on item3 automatically with item4 and item5 as higher
            helper.getBlockEntity(pos, CompactingDrawerTile.class).getHandler().recalculate(item3.toStack(), -1);
            helper.assertResource(cap, 0, item3, 50 * 4 * 5);
            helper.assertResource(cap, 1, item4, 50 * 5);
            helper.assertResource(cap, 2, item5, 50);

            helper.succeed();
        });
    }
}
