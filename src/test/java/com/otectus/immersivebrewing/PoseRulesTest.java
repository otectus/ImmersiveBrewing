package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.client.presentation.anim.BrewerClip;
import com.otectus.immersivebrewing.client.presentation.anim.PoseRules;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Each participant's body follows their own claimed part and their own accepted actions (handoff 8.1). */
class PoseRulesTest {
    private static PoseRules.Hold hold(WorkshopKind kind, int part, boolean contact, boolean deep, boolean carry) {
        return new PoseRules.Hold(kind, part, contact, deep, carry);
    }

    @Test
    void heldPosesFollowTheClaimedPart() {
        assertEquals(BrewerClip.KETTLE_STIR, PoseRules.held(hold(WorkshopKind.KETTLE, WorkshopParts.K_PADDLE, true, false, false)));
        assertEquals(BrewerClip.KETTLE_STIR_DEEP, PoseRules.held(hold(WorkshopKind.KETTLE, WorkshopParts.K_PADDLE, true, true, false)));
        assertEquals(BrewerClip.KETTLE_READY, PoseRules.held(hold(WorkshopKind.KETTLE, WorkshopParts.K_PADDLE, false, false, false)));
        // A helper on the burner is posed for the burner, never for the brewer's paddle.
        assertEquals(BrewerClip.KETTLE_READY, PoseRules.held(hold(WorkshopKind.KETTLE, WorkshopParts.K_BURNER, false, false, false)));
        assertEquals(BrewerClip.CARRY_HOLD, PoseRules.held(hold(WorkshopKind.KETTLE, WorkshopParts.K_RACK, false, false, true)));
        assertEquals(BrewerClip.MORTAR_GRIND, PoseRules.held(hold(WorkshopKind.MORTAR, WorkshopParts.M_PESTLE, true, false, false)));
        assertEquals(BrewerClip.MORTAR_SCRAPE, PoseRules.held(hold(WorkshopKind.MORTAR, WorkshopParts.M_SCRAPER, true, false, false)));
        assertEquals(BrewerClip.ALEMBIC_READY, PoseRules.held(hold(WorkshopKind.ALEMBIC, WorkshopParts.A_BURNER, false, false, false)));
    }

    @Test
    void thereIsNoGenericBrewingLoop() {
        assertNull(PoseRules.held(null), "a player with no claimed part is not posed by holding");
        assertNull(PoseRules.held(hold(WorkshopKind.RACK, 0, false, false, false)), "the rack has no held pose");
    }

    @Test
    void oneShotsFollowAcceptedActions() {
        assertEquals(BrewerClip.MORTAR_PRESS, PoseRules.oneShot(WorkshopKind.MORTAR, StationEffectEvent.Kind.PRESS, 0, 0));
        assertEquals(BrewerClip.POUR_BOTTLE, PoseRules.oneShot(WorkshopKind.KETTLE, StationEffectEvent.Kind.POUR, 0, 0));
        assertEquals(BrewerClip.DOSE_TIP, PoseRules.oneShot(WorkshopKind.KETTLE, StationEffectEvent.Kind.ADDITION, 0, 0));
        assertEquals(BrewerClip.BURNER_TURN, PoseRules.oneShot(WorkshopKind.KETTLE, StationEffectEvent.Kind.VALVE, 0, 0));
        assertEquals(BrewerClip.ALEMBIC_FITTING, PoseRules.oneShot(WorkshopKind.ALEMBIC, StationEffectEvent.Kind.VALVE, 1, WorkshopParts.A_MODE));
        assertEquals(BrewerClip.ALEMBIC_VALVE, PoseRules.oneShot(WorkshopKind.ALEMBIC, StationEffectEvent.Kind.VALVE, 2, WorkshopParts.A_VALVE));
        assertEquals(BrewerClip.ALEMBIC_DIVERTER, PoseRules.oneShot(WorkshopKind.ALEMBIC, StationEffectEvent.Kind.RECEIVER, 1, WorkshopParts.A_DIVERTER));
        assertEquals(BrewerClip.RACK_PACK, PoseRules.oneShot(WorkshopKind.RACK, StationEffectEvent.Kind.COLLECT, 0, 2));
        assertEquals(BrewerClip.RACK_GROUP, PoseRules.oneShot(WorkshopKind.RACK, StationEffectEvent.Kind.COLLECT, 0, 1));
        assertEquals(BrewerClip.SEAL_CLOSE, PoseRules.oneShot(WorkshopKind.KETTLE, StationEffectEvent.Kind.SEAL, 0, 0));
        assertNull(PoseRules.oneShot(WorkshopKind.KETTLE, StationEffectEvent.Kind.COMPLETE, 0, 0), "a completion is the station's, not a gesture");
    }

    @Test
    void everyClipIsReachable() {
        Set<BrewerClip> reached = EnumSet.noneOf(BrewerClip.class);
        for (WorkshopKind kind : WorkshopKind.values()) {
            for (int part = 0; part < 40; part++) {
                for (int bits = 0; bits < 8; bits++) {
                    BrewerClip clip = PoseRules.held(hold(kind, part, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0));
                    if (clip != null) reached.add(clip);
                }
            }
            for (StationEffectEvent.Kind effect : StationEffectEvent.Kind.values()) {
                for (int outcome : new int[] {0, 1, 2, WorkshopParts.A_MODE, WorkshopParts.A_BURNER, WorkshopParts.A_VALVE}) {
                    for (int index : new int[] {0, WorkshopParts.K_PADDLE, WorkshopParts.A_CHARGE}) {
                        BrewerClip clip = PoseRules.oneShot(kind, effect, index, outcome);
                        if (clip != null) reached.add(clip);
                    }
                }
            }
        }
        assertEquals(EnumSet.allOf(BrewerClip.class), reached, "every authored clip is used by some rule");
    }
}
