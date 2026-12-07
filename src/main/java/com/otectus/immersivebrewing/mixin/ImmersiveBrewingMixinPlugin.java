package com.otectus.immersivebrewing.mixin;

import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Guards optional third-party compatibility mixins so standalone installs never attempt to target absent mod classes.
 */
public final class ImmersiveBrewingMixinPlugin implements IMixinConfigPlugin {
    private static final String AEC3D_MIXIN = "com.otectus.immersivebrewing.mixin.compat.AreaEffectCloud3DMixin";

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (AEC3D_MIXIN.equals(mixinClassName)) {
            LoadingModList mods = LoadingModList.get();
            return mods != null && mods.getModFileById("areaeffectcloud3d") != null;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
