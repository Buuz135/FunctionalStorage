package com.buuz135.functionalstorage.inventory.item;

import com.buuz135.functionalstorage.FunctionalStorage;
import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import com.buuz135.functionalstorage.item.FSAttachments;
import com.buuz135.functionalstorage.item.component.SizeProvider;
import com.buuz135.functionalstorage.util.CompactingUtil;
import com.buuz135.functionalstorage.util.Utils;
import com.hrznstudio.titanium.component.inventory.InventoryComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import javax.annotation.Nonnull;
import java.util.List;

public class CompactingStackItemHandler extends CompactingInventoryHandler {

    private final ItemAccess access;
    private final ServerLevel level;

    private final float storageMultiplier;
    private final boolean isVoid;
    private final boolean isCreative;
    private boolean needsRecalculation;

    public CompactingStackItemHandler(ItemAccess access, int slots, float baseSize, ServerLevel level) {
        super(slots);
        this.access = access;
        this.level = level;

        float storageMultiplier = 1f;
        boolean isVoid = false, isCreative = false;

        if (access.getResource().has(FSAttachments.TILE)) {
            var tile = access.getResource().get(FSAttachments.TILE);
            var titaniumData = tile.contains("TitaniumData") ? tile.getCompoundOrEmpty("TitaniumData") : tile;
            var registryAccess = Utils.registryAccess();
            deserializeNBT(registryAccess, titaniumData.getCompoundOrEmpty("handler"));

            var upgrades = new InventoryComponent<>("storage_upgrades", 0, 0, 4);
            upgrades.deserializeNBT(registryAccess, tile.getCompoundOrEmpty("storageUpgrades"));
            storageMultiplier = SizeProvider.calculateAsFactor(upgrades, FSAttachments.ITEM_STORAGE_MODIFIER, baseSize);
            isCreative = ResourceHandlerUtil.contains(upgrades, ItemResource.of(FunctionalStorage.CREATIVE_UPGRADE));

            for (Tag tag : titaniumData.getCompoundOrEmpty("utilityUpgrades").getListOrEmpty("Items")) {
                ItemStack itemStack = Utils.deserialize(registryAccess, (CompoundTag) tag);
                if (itemStack.getItem().equals(FunctionalStorage.VOID_UPGRADE.get())) {
                    isVoid = true;
                }
            }
        }

        this.storageMultiplier = storageMultiplier;
        this.isVoid = isVoid;
        this.isCreative = isCreative;
        this.needsRecalculation = !super.getParent().isEmpty();
    }

    private void ensureRecalculated() {
        if (this.needsRecalculation) {
            this.needsRecalculation = false;
            super.recalculate(super.getParent(), -1);
        }
    }

    @Nonnull
    @Override
    public ItemStack getStackInSlot(int slot) {
        ensureRecalculated();
        return super.getStackInSlot(slot);
    }

    @Override
    public boolean isSetup() {
        ensureRecalculated();
        return super.isSetup();
    }

    @Override
    public void recalculate(ItemStack parent, int parentSlot) {
        this.needsRecalculation = false;
        super.recalculate(parent, parentSlot);
    }

    @Override
    public int getAmount() {
        ensureRecalculated();
        return super.getAmount();
    }

    @Override
    public int getSlotLimit(int slot) {
        ensureRecalculated();
        return super.getSlotLimit(slot);
    }

    @Override
    public int getSlotLimitBase(int slot) {
        ensureRecalculated();
        return super.getSlotLimitBase(slot);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        ensureRecalculated();
        return super.serializeNBT(provider);
    }

    @Override
    public double getTotalAmount() {
        ensureRecalculated();
        return super.getTotalAmount();
    }

    @Override
    public List<CompactingUtil.Result> getResultList() {
        ensureRecalculated();
        return super.getResultList();
    }

    @Override
    public ItemStack getParent() {
        ensureRecalculated();
        return super.getParent();
    }

    @Override
    public ItemResource getResource(int index) {
        ensureRecalculated();
        return super.getResource(index);
    }

    @Override
    public long getAmountAsLong(int index) {
        ensureRecalculated();
        return super.getAmountAsLong(index);
    }

    @Override
    public long getCapacityAsLong(int index, ItemResource resource) {
        ensureRecalculated();
        return super.getCapacityAsLong(index, resource);
    }

    @Override
    public int insert(int index, ItemResource resource, int requested, TransactionContext transaction) {
        ensureRecalculated();
        return super.insert(index, resource, requested, transaction);
    }

    @Override
    public int extract(int index, ItemResource resource, int requested, TransactionContext transaction) {
        ensureRecalculated();
        return super.extract(index, resource, requested, transaction);
    }

    @Override
    public ServerLevel getLevel() {
        return level;
    }

    @Override
    public boolean isVoid() {
        return isVoid;
    }

    @Override
    public boolean isCreative() {
        return isCreative;
    }

    @Override
    public void onContentsUpdated(TransactionContext context) {
        var newCompound = access.getResource().get(FSAttachments.TILE).copy();
        var titaniumData = newCompound.getCompoundOrEmpty("TitaniumData");
        titaniumData.put("handler", serializeNBT(Utils.registryAccess()));
        newCompound.put("TitaniumData", titaniumData);

        var newItem = access.getResource().with(FSAttachments.TILE, newCompound);
        access.exchange(newItem, 1, context);
    }

    @Override
    public void onChange() {

    }

    @Override
    public float getMultiplier() {
        return storageMultiplier;
    }

    @Override
    public boolean isLocked() {
        return true;
    }
}
