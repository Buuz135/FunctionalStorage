package com.buuz135.functionalstorage.test;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public class CountingCustomIngredient implements ICustomIngredient {
    public static final MapCodec<CountingCustomIngredient> CODEC = MapCodec.unit(CountingCustomIngredient::new);
    public static final AtomicInteger ITEMS_CALLS = new AtomicInteger();

    @Override
    public boolean test(ItemStack stack) {
        return stack.is(Items.STICK);
    }

    @Override
    public Stream<Holder<Item>> items() {
        ITEMS_CALLS.incrementAndGet();
        return Stream.of(Items.STICK.builtInRegistryHolder());
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IngredientType<?> getType() {
        return FunctionalStorageTestMod.COUNTING_INGREDIENT_TYPE.get();
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof CountingCustomIngredient;
    }

    @Override
    public int hashCode() {
        return CountingCustomIngredient.class.hashCode();
    }
}
