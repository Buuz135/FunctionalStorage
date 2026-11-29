package com.buuz135.functionalstorage.util;

import com.buuz135.functionalstorage.FunctionalStorage;
import com.buuz135.functionalstorage.recipe.CustomCompactingRecipe;
import com.hrznstudio.titanium.util.RecipeUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.transfer.item.ItemResource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;


/**
 * Some code in this class is from the original Storage Drawers
 * findSimilar
 * findAllMatchingRecipes
 * tryMatch
 * findLowerTier
 */
public class CompactingUtil {

    private final Level level;
    private final int resultAmount;
    private final List<CustomCompactingRecipe> recipes;

    public CompactingUtil(Level level, int resultAmount) {
        this.level = level;
        this.resultAmount = resultAmount;
        this.recipes = (List<CustomCompactingRecipe>) RecipeUtil.getRecipes(level, FunctionalStorage.CUSTOM_COMPACTING_RECIPE_TYPE.value());
    }

    public List<Result> setup(ItemStack stack, int slot) {
        List<Result> results = new ArrayList<>(this.resultAmount);
        for (int i = 0; i < this.resultAmount; i++) {
            results.add(new Result());
        }

        boolean rearrange = slot < 0;
        slot = Math.max(0, slot);

        results.set(slot, new Result(stack, 1));
        for (int i = slot + 1; i < this.resultAmount && !results.get(i - 1).getResult().isEmpty(); i++) {
            var upper = findUpperTier(results.get(i - 1).getResult());
            if (!upper.isEmpty()) {
                upper.setNeeded(upper.getNeeded() * results.get(i - 1).getNeeded());
                results.set(i, upper);
            }
        }

        // If we are allowed to rearrange, try to move up the results as far as possible to make space for inferiour tiers
        // (we prefer superior tiers to optimise storage space but if we can rearrange we try to use up all slots if enough higher tiers don't exist)
        if (rearrange) {
            while (results.getLast().isEmpty()) {
                for (int i = results.size() - 1; i > 0; i--) {
                    results.set(i, results.get(i - 1));
                }
                results.set(0, new Result());
                slot++;
            }
        }

        for (int i = slot - 1; i >= 0 && !results.get(i + 1).getResult().isEmpty(); i--) {
            var lower = findLowerTier(results.get(i + 1).getResult());
            if (!lower.isEmpty()) {
                // If this is the new lowest tier, we need to multiply the needed count of all higher tiers by the needed count of this new lowest tier as the lowest tier will become the parent
                int multiplier = lower.getNeeded();
                for (int j = i + 1; j < results.size(); j++) {
                    results.get(j).setNeeded(results.get(j).getNeeded() * multiplier);
                }
                lower.setNeeded(1);
                results.set(i, lower);
            }
        }

        // If we are allowed to rearrange and we haven't managed to fill up all slots, drag the results down to occupy slots starting with zero
        if (rearrange) {
            while (results.getFirst().isEmpty()) {
                for (int i = 0; i < results.size() - 1; i++) {
                    results.set(i, results.get(i + 1));
                }
                results.set(results.size() - 1, new Result());
            }
        }

        for (Result result : results) {
            if (!result.isEmpty()) {
                result.setNeeded(result.getNeeded() / result.getResult().getCount());
            }
        }

        return results;
    }

    private Result findUpperTier(ItemStack stack){
        for (CustomCompactingRecipe recipe : this.recipes) {
            ItemStack lower = recipe.lowerStack();
            if (ItemStack.isSameItem(lower, stack)) {
                return new Result(recipe.higherStack().copyWithCount(1), lower.getCount());
            }
        }
        //Checking 3x3
        int sizeCheck = 9;
        var container = createContainerAndFill(3, stack);
        List<ItemStack> outputs = findAllMatchingRecipes(container);
        List<ItemStack> realOutputs = new ArrayList<>();
        if (outputs.size() == 0){
            //Checking 2x2
            sizeCheck = 4;
            container = createContainerAndFill(2, stack);
            outputs = findAllMatchingRecipes(container);
        }
        if (stack.is(StorageTags.IGNORE_CRAFTING_CHECK)){
            realOutputs = outputs;
        }else if (outputs.size() > 0){
            for (ItemStack output : outputs) {
                container = createContainerAndFill(1, output);
                List<ItemStack> reversed = findAllMatchingRecipes(container);
                for (ItemStack reversedStack : reversed) {
                    if (reversedStack.getCount() != sizeCheck || !ItemStack.isSameItem(reversedStack, stack)) {
                        continue;
                    }
                    realOutputs.add(output);
                }
            }
        }

        ItemStack similar = findSimilar(stack, realOutputs);
        if (!similar.isEmpty()){
            return new Result(similar, sizeCheck);
        }
        if (realOutputs.size() > 0){
            return new Result(realOutputs.get(0), sizeCheck);
        }
        return new Result(ItemStack.EMPTY, 0);
    }

    private Result findLowerTier(ItemStack stack){
        for (CustomCompactingRecipe recipe : this.recipes) {
            ItemStack lower = recipe.lowerStack();
            if (ItemStack.isSameItem(recipe.higherStack(), stack)) {
                return new Result(lower.copyWithCount(1), lower.getCount());
            }
        }
        List<ItemStack> candidates = new ArrayList<>();
        Map<ItemStack, Integer> candidatesRate = new HashMap<>();
        if (!(level instanceof ServerLevel serverLevel)) return new Result(ItemStack.EMPTY, 0);
        for (var rcp : serverLevel.getServer().getRecipeManager().getRecipes()) {
            if (!(rcp.value() instanceof ShapedRecipe craftingRecipe)) continue;
            ItemStack output = craftingRecipe.display().stream()
                    .map(display -> display.result().resolveForFirstStack(ContextMap.EMPTY))
                    .filter(result -> !result.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
            if (!ItemStack.isSameItem(stack, output)) continue;
            List<Ingredient> ingredients = craftingRecipe.getIngredients().stream().flatMap(java.util.Optional::stream).toList();
            ItemStack match = tryMatch(stack, ingredients);
            if (!match.isEmpty()){
                int recipeSize = ingredients.size();
                if (stack.is(StorageTags.IGNORE_CRAFTING_CHECK)){
                    candidates.add(match);
                    candidatesRate.put(match, recipeSize);
                }
                var container = createContainerAndFill(1, output);
                List<ItemStack> matchStacks = findAllMatchingRecipes(container);
                for (ItemStack matchStack : matchStacks) {
                    if (ItemStack.isSameItem(match, matchStack) && matchStack.getCount() == recipeSize) {
                        candidates.add(match);
                        candidatesRate.put(match, recipeSize);
                        break;
                    }
                }
            }
        }

        ItemStack similar = findSimilar(stack, candidates);
        if (!similar.isEmpty()){
            return new Result(similar, candidatesRate.get(similar));
        }
        if (!candidates.isEmpty()) {
            return new Result(candidates.get(0).copy(), candidatesRate.get(candidates.get(0)));
        }
        return new Result(ItemStack.EMPTY, 0);
    }

    private List<ItemStack> findAllMatchingRecipes(CraftingInput crafting) {
        List<ItemStack> candidates = new ArrayList<>();
        if (!(level instanceof ServerLevel serverLevel)) return candidates;
        for (var rcp : serverLevel.getServer().getRecipeManager().getRecipes()) {
            if (!(rcp.value() instanceof CraftingRecipe recipe)) continue;
            if (recipe.matches(crafting, level)) {
                ItemStack result = recipe.assemble(crafting);
                if (!result.isEmpty())
                    candidates.add(result);
            }
        }
        return candidates;
    }

    private ItemStack findSimilar(ItemStack reference, List<ItemStack> candidates) {
        Identifier referenceName = BuiltInRegistries.ITEM.getKey(reference.getItem());
        for (ItemStack candidate : candidates) {
            Identifier matchName = BuiltInRegistries.ITEM.getKey(candidate.getItem());
            if (referenceName.getNamespace().equals(matchName.getNamespace()))
                return candidate;
        }
        return !candidates.isEmpty() ? candidates.get(0) : ItemStack.EMPTY;
    }


    private ItemStack tryMatch(ItemStack stack, List<Ingredient> ingredients) {
        if (ingredients.size() != 9 && ingredients.size() != 4)
            return ItemStack.EMPTY;

        Ingredient refIngredient = ingredients.get(0);
        List<ItemStack> refMatchingStacks = refIngredient.items().map(ItemStack::new).toList();
        if (refMatchingStacks.isEmpty())
            return ItemStack.EMPTY;

        for (int i = 1, n = ingredients.size(); i < n; i++) {
            Ingredient ingredient = ingredients.get(i);
            ItemStack match = ItemStack.EMPTY;

            for (ItemStack ingItemMatch : refMatchingStacks) {
                if (ingredient.test(ingItemMatch)) {
                    match = ingItemMatch;
                    break;
                }
            }

            if (match.isEmpty())
                return ItemStack.EMPTY;
        }

        ItemStack match = findSimilar(stack, refMatchingStacks);
        if (match.isEmpty())
            match = refMatchingStacks.get(0);

        return match;
    }

    private CraftingInput createContainerAndFill(int size, ItemStack stack){
        return CraftingInput.of(size, size, IntStream.range(0, size * size)
                .mapToObj(i -> stack.copy()).toList());
    }

    public static class Result{
        private ItemStack result;
        private ItemResource resource;
        private int needed;

        public Result() {
            this(ItemStack.EMPTY, 1);
        }

        public Result(ItemStack result, int needed) {
            this.result = result;
            this.resource = ItemResource.of(result);
            this.needed = needed;
        }

        public ItemStack getResult() {
            return result;
        }

        public void setResult(ItemStack result) {
            this.result = result;
            this.resource = ItemResource.of(result);
        }

        public ItemResource getResource() {
            return resource;
        }

        public int getNeeded() {
            return needed;
        }

        public void setNeeded(int needed) {
            this.needed = needed;
        }

        @Override
        public String toString() {
            return "Result{" +
                    "result=" + result +
                    ", needed=" + needed +
                    '}';
        }

        public boolean isEmpty() {
            return resource.isEmpty();
        }
    }

}
