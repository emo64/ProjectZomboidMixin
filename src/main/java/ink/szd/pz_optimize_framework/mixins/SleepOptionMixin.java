package ink.szd.pz_optimize_framework.mixins;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import zombie.iso.ISWorldObjectContextMenuLogic;

// ISWorldObjectContextMenuLogic.doSleepOption
// Patch Sleep retry duration, 1h => 0.16h(10min)
@Debug(export = true)
@Mixin(ISWorldObjectContextMenuLogic.class)
public class SleepOptionMixin {
    @ModifyConstant(method = "doSleepOption", remap = false, constant = @Constant(doubleValue = 1.0))
    private static double sleepDurationThreshold(double original) {
        return 0.16;
    }

    @ModifyConstant(method = "doSleepOption", remap = false, constant = @Constant(floatValue = 0.3F))
    private static float sleepFatigueThreshold(float original) {
        return 0.1F;
    }
}
