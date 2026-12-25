package com.otectus.immersivebrewing;

import com.otectus.immersivebrewing.client.screen.BatchCarrierScreen;
import com.otectus.immersivebrewing.data.BrewProfile;
import com.otectus.immersivebrewing.data.BrewingDefinitions;
import com.otectus.immersivebrewing.data.EffectPolicyDefinition;
import com.otectus.immersivebrewing.data.Exclusions;
import com.otectus.immersivebrewing.data.ReagentProfile;
import com.otectus.immersivebrewing.data.Selector;
import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.menu.BatchCarrierMenu;
import com.otectus.immersivebrewing.minigame.brewing.Disturbance;
import com.otectus.immersivebrewing.minigame.brewing.KettleSetup;
import com.otectus.immersivebrewing.minigame.brewing.Signature;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.ReactionFamilyDefinition;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The protocol 9 wire contract: effect actors, protocol version 9, custom reaction families and serverconfig provenance. */
class ProtocolEightCodecTest {
    @Test
    void effectEventsCarryTheirActor() {
        UUID actor = UUID.randomUUID();
        StationEffectEvent event = new StationEffectEvent(new BlockPos(1, 2, 3), UUID.randomUUID(), UUID.randomUUID(), 7, 100, 3,
                StationEffectEvent.Kind.PRESS, 2, 1, actor);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        event.encode(buf);
        assertEquals(event, StationEffectEvent.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void effectsWithoutAnActorSayNone() {
        StationEffectEvent event = new StationEffectEvent(BlockPos.ZERO, UUID.randomUUID(), UUID.randomUUID(), 1, 1, 0,
                StationEffectEvent.Kind.COMPLETE, 0, 0);
        assertEquals(EffectActor.NONE, event.actor());
    }

    @Test
    void protocolTenAndEffectActors() {
        assertEquals("10", ModNetwork.VERSION);
        UUID actor = UUID.randomUUID();
        assertEquals(EffectActor.NONE, EffectActor.current(), "an actor leaked outside an action");
        UUID seen = EffectActor.as(actor, EffectActor::current);
        assertEquals(actor, seen, "the actor was not current during the action");
        assertEquals(EffectActor.NONE, EffectActor.current(), "the actor outlived the action");
        UUID nested = EffectActor.as(actor, () -> EffectActor.as(null, EffectActor::current));
        assertEquals(EffectActor.NONE, nested, "a nested tick-driven effect must not borrow an actor");
    }

    @Test
    void definitionsRoundTripCustomFamiliesAndOperatorOverrides() {
        ResourceLocation familyId = ResourceLocation.fromNamespaceAndPath("example_alchemy", "gentle_eddies");
        ReactionFamilyDefinition custom = new ReactionFamilyDefinition(
                familyId,
                ReactionFamily.SUSPENDED_BUBBLES,
                ReactionFamily.FLOATING_MOTES,
                0x4FD0C5,
                "Gentle Eddies",
                "Sweep lightly along the surface.",
                0.42, 0.58, true, 0.24,
                new ReactionFamilyDefinition.Agitation(0.38, 1.15, 0.10, 0.14, 0.45, -1, 0.72),
                new ReactionFamilyDefinition.HeatResponse(0.68, 0.55, 0.40),
                new ReactionFamilyDefinition.Settling(0.32, 4.5),
                true, false);

        ResourceLocation reagentId = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "serverconfig/mapping_0");
        ResourceLocation brewId = ResourceLocation.fromNamespaceAndPath("immersive_brewing", "serverconfig/brew_0");
        ReagentProfile reagent = new ReagentProfile(
                reagentId,
                1200,
                new Selector(Set.of(ResourceLocation.fromNamespaceAndPath("minecraft", "amethyst_shard")), Set.of(), Set.of(), Set.of()),
                new ReagentProfile.Preparation(PreparationMode.CRYSTALLINE, 240, 0.60, 0.78, 0.70, 0.86),
                new ReagentProfile.Reaction(brewId, 0.07, 1.1),
                true,
                "serverconfig:reagents.mappings[0]");
        BrewProfile brew = new BrewProfile(
                brewId,
                new KettleSetup.Reaction(Signature.LIGHT_FOAM, 0.42, 0.58, 0.20, 0.46, 0.0),
                null, null, List.of(Disturbance.Kind.values()), 1.0, 0x4FD0C5, "steam");
        EffectPolicyDefinition policy = new EffectPolicyDefinition(
                ResourceLocation.fromNamespaceAndPath("example_alchemy", "policy"), 10,
                new Selector(Set.of(), Set.of(), Set.of("minecraft"), Set.of()),
                EffectPolicyDefinition.Mode.DURATION, 0.80, 1.20);

        BrewingDefinitions original = new BrewingDefinitions(
                17,
                List.of(reagent),
                Map.of(brewId, brew),
                List.of(policy),
                Exclusions.NONE,
                Map.of(familyId, custom));

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        original.write(buf);
        BrewingDefinitions decoded = BrewingDefinitions.read(buf);
        assertEquals(0, buf.readableBytes());

        assertEquals(17, decoded.generation());
        assertTrue(decoded.hasReactionFamily(familyId));
        assertEquals(custom, decoded.reactionFamily(familyId));
        assertFalse(decoded.reactionFamily(familyId).isUnmodifiedBuiltIn());
        assertEquals(1, decoded.reagentProfiles().size());
        ReagentProfile syncedReagent = decoded.reagentProfiles().get(0);
        assertTrue(syncedReagent.operatorOverride());
        assertEquals("serverconfig:reagents.mappings[0]", syncedReagent.provenance());
        assertEquals(brewId, syncedReagent.reaction().profile());
    }

    @Test
    void carrierColorSplitsSafelyAcrossSignedShortContainerDataAndCyclesPresets() {
        for (int rgb : BatchCarrierScreen.PRESET_COLORS) {
            short hi = (short) BatchCarrierMenu.encodeColorHigh(rgb);
            short lo = (short) BatchCarrierMenu.encodeColorLow(rgb);
            assertEquals(rgb, BatchCarrierMenu.decodeColor(hi, lo), "preset color round-trip: 0x" + Integer.toHexString(rgb));
        }
        for (int rgb : new int[] {0x000000, 0xFFFFFF, 0x123456, 0xABCDEF}) {
            short hi = (short) BatchCarrierMenu.encodeColorHigh(rgb);
            short lo = (short) BatchCarrierMenu.encodeColorLow(rgb);
            assertEquals(rgb, BatchCarrierMenu.decodeColor(hi, lo), "arbitrary RGB round-trip: 0x" + Integer.toHexString(rgb));
        }

        int current = BatchCarrierScreen.PRESET_COLORS[0];
        for (int i = 0; i < BatchCarrierScreen.PRESET_COLORS.length; i++) {
            assertEquals(BatchCarrierScreen.PRESET_COLORS[i], current);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            new CarrierSettingsC2S(1, CarrierSettingsC2S.Action.SET_COLOR, current | 0xFF000000, "").encode(buf);
            CarrierSettingsC2S decoded = CarrierSettingsC2S.decode(buf);
            assertEquals(0, buf.readableBytes());
            current = BatchCarrierScreen.nextColor(decoded.value());
        }
        assertEquals(BatchCarrierScreen.PRESET_COLORS[0], current);
    }
}
