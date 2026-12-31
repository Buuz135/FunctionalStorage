package com.buuz135.functionalstorage.test;

import com.buuz135.functionalstorage.FunctionalStorage;
import com.buuz135.functionalstorage.util.StorageTransferUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.EmptyResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.testframework.DynamicTest;
import net.neoforged.testframework.annotation.ForEachTest;
import net.neoforged.testframework.annotation.TestHolder;
import net.neoforged.testframework.gametest.EmptyTemplate;
import net.neoforged.testframework.gametest.GameTest;

import java.util.concurrent.atomic.AtomicInteger;

@ForEachTest(idPrefix = "armory_cabinet_")
public class ArmoryCabinetTests {

    @GameTest
    @EmptyTemplate
    @TestHolder(description = "Inserting a filled compacting drawer into an armory cabinet does not trigger recipe display scans or stall the tick")
    static void testCompactingDrawerInsertDoesNotProbeRecipes(FSTestHelper helper) {
        var compactingPos = new BlockPos(1, 0, 1);
        helper.setCompactingDrawer(compactingPos);
        var compactingCap = helper.requireCapability(Capabilities.Item.BLOCK, compactingPos, Direction.UP);
        // Place diamond in slot 1 so slot 0 is empty and recalculate() exercises CompactingUtil.findLowerTier
        StorageTransferUtil.insert(compactingCap, 1, ItemResource.of(Items.DIAMOND), 16, true);
        var compactingDrawerItem = helper.dropAndDestroy(compactingPos);

        var armoryPos = new BlockPos(2, 0, 1);
        helper.setBlock(armoryPos, FunctionalStorage.ARMORY_CABINET.getBlock());
        var armoryCap = helper.requireCapability(Capabilities.Item.BLOCK, armoryPos, Direction.UP);

        CountingCustomIngredient.ITEMS_CALLS.set(0);
        int inserted;
        try (var tx = Transaction.openRoot()) {
            inserted = armoryCap.insert(ItemResource.of(compactingDrawerItem), 1, tx);
            tx.commit();
        }
        int callsDuringArmoryInsert = CountingCustomIngredient.ITEMS_CALLS.get();

        helper.assertValueEqual(0, inserted, "compacting drawer should be rejected by armory cabinet");
        helper.assertValueEqual(0, callsDuringArmoryInsert, "custom ingredient display calls during armory insert");

        // Even an explicit slot-by-slot insertion loop across all 4096 slots must not invoke recipe displays
        CountingCustomIngredient.ITEMS_CALLS.set(0);
        try (var tx = Transaction.openRoot()) {
            var resource = ItemResource.of(compactingDrawerItem);
            for (int i = 0; i < armoryCap.size(); i++) {
                helper.assertValueEqual(0, armoryCap.insert(i, resource, 1, tx), "indexed insert rejected");
            }
        }
        helper.assertValueEqual(0, CountingCustomIngredient.ITEMS_CALLS.get(), "custom ingredient display calls during indexed 4096-slot loop");

        // Probing the CompactingDrawerItem capability alone must not scan recipes either
        CountingCustomIngredient.ITEMS_CALLS.set(0);
        var itemCap = helper.requireCapability(Capabilities.Item.ITEM, compactingDrawerItem);
        helper.assertValueEqual(0, CountingCustomIngredient.ITEMS_CALLS.get(), "custom ingredient display calls during capability lookup");

        // Actually reading the capability should lazily recalculate and still never touch unrelated recipe displays
        helper.assertValueEqual(Items.DIAMOND, itemCap.getResource(1).getItem(), "compacting item slot 1");
        helper.assertValueEqual(16, itemCap.getAmountAsInt(1), "compacting item slot 1 amount");
        helper.assertValueEqual(Items.DIAMOND_BLOCK, itemCap.getResource(2).getItem(), "compacting item slot 2");
        helper.assertValueEqual(1, itemCap.getAmountAsInt(2), "compacting item slot 2 amount");
        helper.assertValueEqual(0, CountingCustomIngredient.ITEMS_CALLS.get(), "custom ingredient display calls during compacting recalculation");

        helper.succeed();
    }

    @GameTest
    @EmptyTemplate
    @TestHolder(description = "Armory cabinet skips capability probes for ineligible items and probes eligible inventory items at most once per insert")
    static void testCapabilityProbeCounts(DynamicTest test) {
        var nonArmoryContainer = test.registrationHelper().items().registerItem(
                "non_armory_container",
                props -> new Item(props.stacksTo(1))
        );
        var equippableContainer = test.registrationHelper().items().registerItem(
                "equippable_container",
                props -> new Item(props.stacksTo(1).equippable(EquipmentSlot.CHEST))
        );

        var nonArmoryProbes = new AtomicInteger();
        var equippableProbes = new AtomicInteger();

        test.registrationHelper().eventListeners().accept((RegisterCapabilitiesEvent event) -> {
            event.registerItem(Capabilities.Item.ITEM, (stack, access) -> {
                nonArmoryProbes.incrementAndGet();
                return EmptyResourceHandler.instance();
            }, nonArmoryContainer.get());
            event.registerItem(Capabilities.Item.ITEM, (stack, access) -> {
                equippableProbes.incrementAndGet();
                return EmptyResourceHandler.instance();
            }, equippableContainer.get());
        });

        test.onGameTest(FSTestHelper.class, helper -> {
            var pos = new BlockPos(1, 0, 1);
            helper.setBlock(pos, FunctionalStorage.ARMORY_CABINET.getBlock());
            var armoryCap = helper.requireCapability(Capabilities.Item.BLOCK, pos, Direction.UP);

            nonArmoryProbes.set(0);
            try (var tx = Transaction.openRoot()) {
                var resource = ItemResource.of(nonArmoryContainer.get());
                helper.assertValueEqual(0, armoryCap.insert(resource, 1, tx), "non-armory container rejected");
                for (int i = 0; i < armoryCap.size(); i++) {
                    helper.assertValueEqual(0, armoryCap.insert(i, resource, 1, tx), "indexed non-armory container rejected");
                }
            }
            helper.assertValueEqual(0, nonArmoryProbes.get(), "capability probes for ineligible container");

            equippableProbes.set(0);
            try (var tx = Transaction.openRoot()) {
                helper.assertValueEqual(0, armoryCap.insert(ItemResource.of(equippableContainer.get()), 1, tx), "equippable container rejected");
            }
            helper.assertValueEqual(1, equippableProbes.get(), "capability probes for eligible container on indexless insert");

            helper.succeed();
        });
    }

    @GameTest
    @EmptyTemplate
    @TestHolder(description = "Armory cabinet preserves item certification rules and transaction semantics")
    static void testCertificationAndTransactions(FSTestHelper helper) {
        var pos = new BlockPos(1, 0, 1);
        helper.setBlock(pos, FunctionalStorage.ARMORY_CABINET.getBlock());
        var armoryCap = helper.requireCapability(Capabilities.Item.BLOCK, pos, Direction.UP);

        // Eligible items
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.DIAMOND_SWORD)), "diamond sword should be valid");
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.DIAMOND_CHESTPLATE)), "diamond chestplate should be valid");
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.ENCHANTED_BOOK)), "enchanted book should be valid");
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.MUSIC_DISC_13)), "music disc should be valid");
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.CARROT_ON_A_STICK)), "damageable unstackable item should be valid");
        helper.assertTrue(armoryCap.isValid(0, ItemResource.of(Items.LEATHER_HORSE_ARMOR)), "equippable unstackable item should be valid");

        // Ineligible items
        helper.assertFalse(armoryCap.isValid(0, ItemResource.of(Items.COBBLESTONE)), "stackable block should be rejected");
        helper.assertFalse(armoryCap.isValid(0, ItemResource.of(Items.DIAMOND)), "stackable item should be rejected");
        helper.assertFalse(armoryCap.isValid(0, ItemResource.of(Items.SHULKER_BOX)), "shulker box should be rejected");
        helper.assertFalse(armoryCap.isValid(0, ItemResource.of(FunctionalStorage.COMPACTING_DRAWER.asItem())), "compacting drawer should be rejected");
        helper.assertFalse(armoryCap.isValid(0, ItemResource.of(FunctionalStorage.DRAWER_TYPES.get(FunctionalStorage.DrawerType.X_1).getFirst().getBlock().asItem())), "regular drawer should be rejected");

        var sword = ItemResource.of(Items.DIAMOND_SWORD);

        // Aborted multi-item insert must roll back cleanly
        try (var tx = Transaction.openRoot()) {
            helper.assertValueEqual(armoryCap.insert(sword, 3, tx), 3, "simulated multi-insert");
        }
        helper.assertValueEqual(armoryCap.getAmountAsInt(0), 0, "aborted insert rolled back slot 0");
        helper.assertValueEqual(armoryCap.getAmountAsInt(1), 0, "aborted insert rolled back slot 1");
        helper.assertValueEqual(armoryCap.getAmountAsInt(2), 0, "aborted insert rolled back slot 2");

        // Committed multi-item insert populates sequential empty slots
        try (var tx = Transaction.openRoot()) {
            helper.assertValueEqual(armoryCap.insert(sword, 3, tx), 3, "committed multi-insert");
            tx.commit();
        }
        helper.assertResource(armoryCap, 0, Items.DIAMOND_SWORD, 1);
        helper.assertResource(armoryCap, 1, Items.DIAMOND_SWORD, 1);
        helper.assertResource(armoryCap, 2, Items.DIAMOND_SWORD, 1);
        helper.assertValueEqual(armoryCap.getAmountAsInt(3), 0, "slot 3 remains empty");

        // Extracting 2 swords leaves 1 remaining in slot 2
        try (var tx = Transaction.openRoot()) {
            helper.assertValueEqual(armoryCap.extract(sword, 2, tx), 2, "extracted two swords");
            tx.commit();
        }
        helper.assertValueEqual(armoryCap.getAmountAsInt(0), 0, "slot 0 emptied");
        helper.assertValueEqual(armoryCap.getAmountAsInt(1), 0, "slot 1 emptied");
        helper.assertResource(armoryCap, 2, Items.DIAMOND_SWORD, 1);

        helper.succeed();
    }
}
