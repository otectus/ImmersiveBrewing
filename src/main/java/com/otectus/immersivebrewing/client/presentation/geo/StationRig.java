package com.otectus.immersivebrewing.client.presentation.geo;

import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * One station instance's GeckoLib animatable (client only, never saved): its own instance cache, no controllers. Every Kettle,
 * Mortar, Alembic and Rack in the world, and every station of a Ponder demonstration, gets its own, so no mutable playback
 * state is shared; resource definitions (models, clips) are shared through GeckoLib's cache. The block entities themselves
 * stay free of library types.
 */
final class StationRig implements GeoAnimatable {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object object) {
        return 0;
    }
}
