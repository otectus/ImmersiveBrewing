package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.blockentity.StationVisual;
import com.otectus.immersivebrewing.client.presentation.StationVisualCache;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/** Regression coverage for sparse snapshot continuity: no world-time angle jumps or stale endless motion. */
class StationVisualCacheTest {
    private static StationVisual visual(long revision, float circulation, UUID job) {
        StationVisual base = new StationVisual(0, 0, 0, circulation, 0, 0, true);
        return base.withContext(new StationVisual.Context(new UUID(1, 2), job, revision, revision * 5, 0,
                null, StationVisual.Activity.WORKING, StationVisual.NONE, 1));
    }
    @Test void integratesAndStopsWhenSnapshotGoesStale() {
        StationVisualCache.clear(); UUID job = new UUID(3, 4);
        float start = StationVisualCache.paddleAngle("overworld", 7, 0, 0, visual(1, 1, job), 1);
        float moving = StationVisualCache.paddleAngle("overworld", 7, 5, 0, visual(2, 1, job), 1);
        float stale = StationVisualCache.paddleAngle("overworld", 7, 30, 0, visual(2, 1, job), 1);
        float later = StationVisualCache.paddleAngle("overworld", 7, 45, 0, visual(2, 1, job), 1);
        assertNotEquals(start, moving); assertEquals(stale, later, .001F);
    }
    @Test void jobReplacementStartsFreshPose() {
        StationVisualCache.clear();
        StationVisualCache.paddleAngle("overworld", 7, 0, 0, visual(1, 1, new UUID(3,4)), 1);
        assertEquals(20F, StationVisualCache.paddleAngle("overworld", 7, 6, 0, visual(2, -1, new UUID(5,6)), 1), .001F);
    }

    @Test void sharedColorPairMatchesAcrossReactingAndHeldStagesIncludingBlack() {
        int[] stageColors = new int[] {0x385DC6, 0x000000, 0x7CAFC6};
        // Dose 0: holds base input color
        assertArrayEquals(new int[] {0x385DC6, 0x385DC6},
                com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(stageColors, 0, false));
        // Dose 1 reacting: blends 0 -> 1 (black 0x000000 preserved as valid RGB)
        assertArrayEquals(new int[] {0x385DC6, 0x000000},
                com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(stageColors, 1, true));
        // Dose 1 finished / waiting dose: holds 1 (0x000000)
        assertArrayEquals(new int[] {0x000000, 0x000000},
                com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(stageColors, 1, false));
        // Dose 2 reacting: blends 1 -> 2
        assertArrayEquals(new int[] {0x000000, 0x7CAFC6},
                com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(stageColors, 2, true));
        // Dose 2 resting/ready: holds 2
        assertArrayEquals(new int[] {0x7CAFC6, 0x7CAFC6},
                com.otectus.immersivebrewing.blockentity.StationPresentations.colorPair(stageColors, 2, false));
    }

    @Test void kettleSurfaceRipplePeakClampsFollowSpec() {
        assertEquals(0.18F, com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(2, false, 1.0, 0.0), 1e-4F);
        assertEquals(0.35F, com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(3, false, 1.0, 0.0), 1e-4F);
        assertEquals(0.05F, com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(2, true, 1.0, 0.0), 1e-4F);
        assertEquals(0.09F, com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(2, false, 0.5, 0.0), 1e-4F);
        assertEquals(0.0F, com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(4, false, 0.0, 0.0), 1e-4F);
        assertTrue(com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(2, true, 1.0, 0.9)
                < com.otectus.immersivebrewing.client.presentation.KettleSurface.peakCap(2, true, 1.0, 0.0));
    }

    @Test void sharedSoundGainHelperAppliesLayerMultipliersIndependently() {
        assertEquals(0.25F, com.otectus.immersivebrewing.client.sound.BrewingSounds.gain(
                com.otectus.immersivebrewing.client.sound.BrewingSounds.Layer.LOOP, 0.5, 0.5, 1.0, 1.0), 1e-5F);
        assertEquals(0.50F, com.otectus.immersivebrewing.client.sound.BrewingSounds.gain(
                com.otectus.immersivebrewing.client.sound.BrewingSounds.Layer.CONTACT, 0.5, 0.0, 0.0, 0.0), 1e-5F);
        assertEquals(0.30F, com.otectus.immersivebrewing.client.sound.BrewingSounds.gain(
                com.otectus.immersivebrewing.client.sound.BrewingSounds.Layer.WARNING, 1.0, 1.0, 0.6, 0.5), 1e-5F);
        assertEquals(0.60F, com.otectus.immersivebrewing.client.sound.BrewingSounds.gain(
                com.otectus.immersivebrewing.client.sound.BrewingSounds.Layer.COMPLETE, 0.0, 0.0, 0.6, 0.0), 1e-5F);
    }
}
