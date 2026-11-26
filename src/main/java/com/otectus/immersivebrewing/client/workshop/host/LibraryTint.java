package com.otectus.immersivebrewing.client.workshop.host;

import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.client.renderer.MultiBufferSource;

/** Diegesis's see-through buffers. Reached only through {@link SeeThroughItems}, and only with the library installed. */
final class LibraryTint {
    static MultiBufferSource tinted(MultiBufferSource buffers, int argb) {
        return DiegesisClient.tinted(buffers, argb);
    }

    private LibraryTint() {}
}
