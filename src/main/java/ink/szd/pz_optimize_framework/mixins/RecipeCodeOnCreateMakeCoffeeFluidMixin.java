package ink.szd.pz_optimize_framework.mixins;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import zombie.characters.IsoGameCharacter;
import zombie.entity.components.crafting.recipe.CraftRecipeData;
import zombie.entity.components.fluids.FluidContainer;
import zombie.entity.components.fluids.FluidType;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Food;
import zombie.scripting.logic.RecipeCodeOnCreate;
import zombie.scripting.objects.ItemKey;

/**
 * Injects fluid filling logic into the existing RecipeCodeOnCreate.makeCoffee method.
 * <p>
 * Vanilla coffee machine recipes route through RecipeCodeOnCreate.makeCoffee, whose default
 * logic generates an ItemKey.Food.COFFEE_2. Consequently, coffee is treated as Food (consumed via Eat())
 * rather than a fluid like alcohol. Our overridden recipe replaces the output with a cup containing a FluidContainer.
 * <p>
 * This injects at the HEAD of makeCoffee: if the produced item contains a FluidContainer,
 * it fills it with Coffee fluid and cancels the vanilla logic.
 */
@Debug(export = true)
@Mixin(RecipeCodeOnCreate.class)
public class RecipeCodeOnCreateMakeCoffeeFluidMixin {
    @Inject(method = "makeCoffee", at = @At("HEAD"), remap = false, cancellable = true)
    private static void pzOptFillBeverageContainer(CraftRecipeData data, IsoGameCharacter character, CallbackInfo ci) {
        if (data == null || data.getAllCreatedItems().isEmpty()) {
            return;
        }
        InventoryItem result = data.getAllCreatedItems().getFirst();
        FluidContainer container = result.getFluidContainer();
        if (container == null) {
            return;
        }
        container.addFluid(FluidType.Coffee, container.getFreeCapacity());
        result.addExtraItem(ItemKey.Food.COFFEE_2);
        ci.cancel();
    }
}