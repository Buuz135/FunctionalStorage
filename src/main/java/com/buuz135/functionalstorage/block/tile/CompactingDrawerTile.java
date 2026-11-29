package com.buuz135.functionalstorage.block.tile;

import com.buuz135.functionalstorage.FunctionalStorage;
import com.buuz135.functionalstorage.client.gui.DrawerInfoGuiAddon;
import com.buuz135.functionalstorage.inventory.CompactingInventoryHandler;
import com.buuz135.functionalstorage.item.FSAttachments;
import com.buuz135.functionalstorage.world.CompactingDrawerTracker;
import com.hrznstudio.titanium.annotation.Save;
import com.hrznstudio.titanium.block.BasicTileBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.VisibleForTesting;

public class CompactingDrawerTile extends ItemControllableDrawerTile<CompactingDrawerTile> implements CompactingDrawerTracker.ReloadListener {
    private final int slots;

    @Save
    public CompactingInventoryHandler handler;
    @Save
    private boolean hasCheckedRecipes;

    @VisibleForTesting
    public long lastRecipeCheckTime;

    public CompactingDrawerTile(BasicTileBlock<CompactingDrawerTile> base, BlockEntityType<CompactingDrawerTile> blockEntityType, BlockPos pos, BlockState state, int slots) {
        super(base, blockEntityType, pos, state, new DrawerProperties(8, FSAttachments.ITEM_STORAGE_MODIFIER));
        this.slots = slots;
        this.handler = new CompactingInventoryHandler(slots) {
            @Override
            public void onChange() {
                CompactingDrawerTile.this.markForUpdate();
            }

            @Override
            public float getMultiplier() {
                return getStorageMultiplier();
            }

            @Override
            public boolean isVoid() {
                return CompactingDrawerTile.this.isVoid();
            }

            @Override
            public boolean isCreative() {
                return CompactingDrawerTile.this.isCreative();
            }

            @Override
            public boolean isLocked() {
                return CompactingDrawerTile.this.isLocked();
            }

            @Override
            public Level getLevel() {
                return CompactingDrawerTile.this.level;
            }
        };
        this.hasCheckedRecipes = false;
    }

    @Override
    public void initClient() {
        super.initClient();
        addGui();
    }

    protected void addGui() {
        if (slots == 3) {
            addGuiAddonFactory(() -> new DrawerInfoGuiAddon(64, 16,
                    com.buuz135.functionalstorage.util.Utils.resourceLocation(FunctionalStorage.MOD_ID, this instanceof CompactingFramedDrawerTile ? "textures/block/framed_front_compacting.png" : "textures/block/compacting_drawer_front.png"),
                    3,
                    integer -> {
                        if (integer == 0) return Pair.of(28, 28);
                        if (integer == 1) return Pair.of(4, 28);
                        return Pair.of(16, 4);
                    },
                    integer -> getStorage().getStackInSlot(integer),
                    integer -> getStorage().getSlotLimit(integer),
                    integer -> getHandler().getResultList().get(integer).getResult()
            ));
        } else if (slots == 2) {
            addGuiAddonFactory(() -> new DrawerInfoGuiAddon(64, 16,
                    com.buuz135.functionalstorage.util.Utils.resourceLocation(FunctionalStorage.MOD_ID, "textures/block/simple_compacting_drawer_front.png"),
                    2,
                    integer -> {
                        if (integer == 0) return Pair.of(16, 28);
                        if (integer == 1) return Pair.of(16, 4);
                        return Pair.of(16, 4);
                    },
                    integer -> getStorage().getStackInSlot(integer),
                    integer -> getStorage().getSlotLimit(integer),
                    integer -> getHandler().getResultList().get(integer).getResult()
            ));
        }
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state, CompactingDrawerTile blockEntity) {
        super.serverTick(level, pos, state, blockEntity);
        if (!hasCheckedRecipes) {
            handler.recalculate(handler.getParent(), -1);
            hasCheckedRecipes = true;
            lastRecipeCheckTime = level.getGameTime();
        }
    }

    @Override
    public InteractionResult onSlotActivated(Player playerIn, InteractionHand hand, Direction facing, double hitX, double hitY, double hitZ, int slot) {
        ItemStack stack = playerIn.getItemInHand(hand);
        if (stack.getItem().equals(FunctionalStorage.CONFIGURATION_TOOL.get()) || stack.getItem().equals(FunctionalStorage.LINKING_TOOL.get())) return InteractionResult.PASS;
        if (!handler.isSetup() && slot != -1 && isServer() && handler.isValid(slot, ItemResource.of(stack))) {
            stack = playerIn.getItemInHand(hand).copy();
            stack.setCount(1);
            handler.recalculate(stack, slot);
            markForUpdate();
        }
        return super.onSlotActivated(playerIn, hand, facing, hitX, hitY, hitZ, slot);
    }

    @Override
    public int getStorageSlotAmount() {
        return 3;
    }

    @Override
    public CompactingInventoryHandler getStorage() {
        return handler;
    }

    @Override
    protected boolean canChangeMultiplier(double newSizeMultiplier) {
        for (int i = 0; i < getStorage().getSlots(); i++) {
            var stored = getStorage().getStackInSlot(i);
            if (!stored.isEmpty() && stored.getCount() > Math.min(Integer.MAX_VALUE, Math.floor(newSizeMultiplier * getHandler().getSlotLimitBase(i)))) {
                return false;
            }
        }
        return true;
    }

    @NotNull
    @Override
    public CompactingDrawerTile getSelf() {
        return this;
    }

    public CompactingInventoryHandler getHandler() {
        return handler;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel sl) {
            CompactingDrawerTracker.getInstance(sl).addPosition(getBlockPos());
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel sl) {
            CompactingDrawerTracker.getInstance(sl).removePosition(getBlockPos());
        }
    }

    @Override
    public void afterReload() {
        this.hasCheckedRecipes = false;
    }
}
