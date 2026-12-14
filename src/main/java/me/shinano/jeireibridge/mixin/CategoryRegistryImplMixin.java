package me.shinano.jeireibridge.mixin;

import me.shinano.jeireibridge.BridgeConfig;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.impl.client.registry.category.CategoryRegistryImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CategoryRegistryImpl.class, remap = false)
public abstract class CategoryRegistryImplMixin {
    @Inject(
            method = "acceptPlugin(Lme/shedaniel/rei/api/client/plugins/REIClientPlugin;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void jeireibridge$suppressOtherCategories(REIClientPlugin plugin, CallbackInfo ci) {
        if (plugin != null && BridgeConfig.shouldSuppressReiPlugin(plugin.getClass().getName())) {
            ci.cancel();
        }
    }
}
