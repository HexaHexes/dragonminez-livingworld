package com.dmzlwfusion.mixin;

import com.dmzlivingworld.training.LWLessonManager;
import com.dragonminez.common.init.entities.PunchMachineEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lesson target hits (issue #16 T4). PunchMachineEntity overrides hurt and returns false
 * before any Forge damage hook for strike and kiblast damage, so lesson hits cannot be
 * observed through events - the same conclusion Sparking reached with its TrainingTargetMixin.
 * The handler is inert for machines that carry no lesson marker: it returns immediately and
 * vanilla behaviour runs untouched. A consumed hit cancels vanilla with {@code false}
 * (damage not applied), matching Sparking's cancellation value. SRG method name plus
 * {@code remap = false} follows SanctionedMatchDamageMixin: the dev run remaps our refmap
 * through output.srg, production matches SRG natively.
 */
@Mixin(value = PunchMachineEntity.class, remap = false)
public abstract class PunchMachineLessonTargetMixin {
    @Inject(
            method = "m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void dmzlivingworld$lessonTarget(DamageSource source, float amount,
                                             CallbackInfoReturnable<Boolean> cir) {
        if (LWLessonManager.hitTarget((Entity) (Object) this, source)) {
            cir.setReturnValue(false);
        }
    }
}
