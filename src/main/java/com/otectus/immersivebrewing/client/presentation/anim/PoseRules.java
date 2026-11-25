package com.otectus.immersivebrewing.client.presentation.anim;

import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import org.jetbrains.annotations.Nullable;

/**
 * Which body clip a player gets (pure: no client or library classes; {@code PoseRulesTest} covers it).
 * <ul>
 * <li>{@link #held}: from the part this player has claimed at a station (the station's synced lease list, which names each
 * holder): the paddle at the surface or the bottom, the pestle grinding or resting, the scraper, a carried bottle or dose cup,
 * an Alembic control. A helper on the burner is posed for the burner, never for the brewer's paddle. A player with no claimed
 * part is not posed by holding: there is no generic "brewing" loop.</li>
 * <li>{@link #oneShot}: from an accepted effect that names this player as its actor (protocol 7): a press, a pour, a dose, a
 * burner or valve turn, the clamp, the fitting, the diverter, a charge, a fill or a collection, a placement, a seal or an
 * opening, a rack placement, collection, group take or packing. Effects of a station's own tick have no actor and pose no
 * one; reclamation running unattended moves only the machine.</li>
 * </ul>
 */
public final class PoseRules {
    /** A claimed part as the lease list reports it. */
    public record Hold(WorkshopKind kind, int part, boolean contact, boolean deep, boolean carry) {}

    @Nullable
    public static BrewerClip held(@Nullable Hold hold) {
        if (hold == null) return null;
        return switch (hold.kind()) {
            case MORTAR -> hold.part() == WorkshopParts.M_PESTLE ? hold.contact() ? BrewerClip.MORTAR_GRIND : BrewerClip.MORTAR_READY
                    : hold.part() == WorkshopParts.M_SCRAPER ? hold.contact() ? BrewerClip.MORTAR_SCRAPE : BrewerClip.MORTAR_READY
                    : hold.carry() ? BrewerClip.CARRY_HOLD : BrewerClip.MORTAR_READY;
            case KETTLE -> hold.carry() ? BrewerClip.CARRY_HOLD
                    : hold.part() == WorkshopParts.K_PADDLE ? hold.contact() ? hold.deep() ? BrewerClip.KETTLE_STIR_DEEP : BrewerClip.KETTLE_STIR
                    : BrewerClip.KETTLE_READY : BrewerClip.KETTLE_READY;
            case ALEMBIC -> hold.carry() ? BrewerClip.CARRY_HOLD : BrewerClip.ALEMBIC_READY;
            case RACK -> null;
        };
    }

    @Nullable
    public static BrewerClip oneShot(WorkshopKind kind, StationEffectEvent.Kind effect, int index, int outcome) {
        return switch (kind) {
            case MORTAR -> switch (effect) {
                case PRESS -> BrewerClip.MORTAR_PRESS;
                case COMPLETE, COLLECT -> BrewerClip.MORTAR_COLLECT;
                case LOAD -> BrewerClip.STATION_PLACE;
                case SEAL -> BrewerClip.SEAL_CLOSE;
                case RESUME -> BrewerClip.UNSEAL_OPEN;
                default -> null;
            };
            case KETTLE -> switch (effect) {
                case VALVE -> BrewerClip.BURNER_TURN;
                case POUR -> BrewerClip.POUR_BOTTLE;
                case ADDITION -> BrewerClip.DOSE_TIP;
                case FILL, COLLECT -> BrewerClip.FILL_TAKE;
                case GRAB -> index == WorkshopParts.K_PADDLE ? BrewerClip.PADDLE_TAKE : null;
                case LOAD, WATER, RECOVERY_INSTALL -> BrewerClip.STATION_PLACE;
                case SEAL -> BrewerClip.SEAL_CLOSE;
                case RESUME -> BrewerClip.UNSEAL_OPEN;
                default -> null;
            };
            case ALEMBIC -> switch (effect) {
                case VALVE -> outcome == WorkshopParts.A_MODE ? BrewerClip.ALEMBIC_FITTING
                        : outcome == WorkshopParts.A_BURNER ? BrewerClip.ALEMBIC_BURNER : BrewerClip.ALEMBIC_VALVE;
                case RECEIVER -> BrewerClip.ALEMBIC_DIVERTER;
                case LOAD -> index == WorkshopParts.A_CHARGE ? BrewerClip.ALEMBIC_CHARGE : BrewerClip.STATION_PLACE;
                case POUR -> BrewerClip.ALEMBIC_CHARGE;
                case SEAL, RESUME -> BrewerClip.ALEMBIC_CLAMP;
                case COLLECT -> BrewerClip.FILL_TAKE;
                case WATER, RECOVERY_INSTALL -> BrewerClip.STATION_PLACE;
                default -> null;
            };
            case RACK -> switch (effect) {
                case LOAD -> BrewerClip.RACK_PLACE;
                case COLLECT -> outcome == 2 ? BrewerClip.RACK_PACK : outcome == 1 ? BrewerClip.RACK_GROUP : BrewerClip.RACK_COLLECT;
                default -> null;
            };
        };
    }

    /** How long a one-shot plays before the held pose returns, in ticks. */
    public static int duration(BrewerClip clip) {
        return clip.length + 2;
    }

    private PoseRules() {}
}
