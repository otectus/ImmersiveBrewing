package com.otectus.immersivebrewing.client.presentation.anim;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.interaction.EffectActor;
import com.otectus.immersivebrewing.network.packet.StationEffectEvent;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The brewer's body on playerAnimator (Forge 1.20.1, {@code 1.0.2-rc1+1.20}); with {@link BrewerLayer} the only code that
 * touches the library. One layer per client player, local and remote, created by the library's per-player factory and stored
 * as that player's associated animation {@link #LAYER}; only this layer is ever changed, other mods' layers never.
 *
 * <p>Every client tick each player is matched to the station where the synced lease list names them, and {@link PoseRules}
 * pick the held clip from their own claimed part; accepted effects naming them (protocol 7) start a one-shot. The same pose is
 * seen by the brewer in third person and by every watcher, a late watcher included, and never from anyone's raw input; a
 * stale or repeated event changes nothing. The layer stops at once when the player no longer holds a part there (the lease
 * ended: leaving, damage, a teleport, death, logout) and is never kept while riding, swimming, sleeping, gliding, using an item
 * or spectating. Root position and movement stay the game's.</p>
 *
 * <p>Priority {@value #PRIORITY}: above idle weapon poses and the library's example layers, below combat attack layers (2000),
 * so a real attack takes the arms at once (the brewer's work then ends through its own rules: damage leaves the view). The
 * sister mods use the same priority with their own layer ids. Missing clips are reported once and leave the body plain.</p>
 */
public final class BrewerPoses {
    public static final ResourceLocation LAYER = ImmersiveBrewing.id("work");
    public static final int PRIORITY = 1100;
    private static final int FADE = 4;
    private static final int RESCAN_TICKS = 10;
    private static final double STATION_RANGE_SQR = 64;
    private static boolean registered;
    private static boolean failed;
    private static final Set<ResourceLocation> MISSING = new HashSet<>();
    private static final Map<AbstractClientPlayer, Track> TRACKS = new WeakHashMap<>();
    /** Recently handled effects (position and sequence), so a repeated delivery never replays a gesture. */
    private static final ArrayDeque<String> SEEN = new ArrayDeque<>();
    private static final Set<String> SEEN_SET = new HashSet<>();

    /** One player's pose state on this client. */
    private static final class Track {
        @Nullable
        BlockPos station;
        int rescan;
        @Nullable
        BrewerClip playing;
        @Nullable
        BrewerClip oneShot;
        @Nullable
        BlockPos oneShotAt;
        int oneShotLeft;
    }

    /** Registers the per-player layer factory once, during client setup. */
    public static void register() {
        if (registered) return;
        registered = true;
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, PRIORITY, BrewerLayer::new);
    }

    @Nullable
    private static BrewerLayer layer(AbstractClientPlayer player) {
        if (failed || !registered) return null;
        try {
            IAnimation animation = PlayerAnimationAccess.getPlayerAssociatedData(player).get(LAYER);
            return animation instanceof BrewerLayer layer ? layer : null;
        } catch (IllegalArgumentException | LinkageError e) {
            failed = true;
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: playerAnimator is not working; brewer body poses are off", e);
            return null;
        }
    }

    /** The clip's asset (the reduced twin when asked, the full clip if a pack removed the twin), or null. */
    @Nullable
    public static KeyframeAnimation animation(BrewerClip clip, boolean reduced) {
        KeyframeAnimation animation = PlayerAnimationRegistry.getAnimation(clip.id(reduced)) instanceof KeyframeAnimation kf ? kf : null;
        if (animation == null && reduced && PlayerAnimationRegistry.getAnimation(clip.id(false)) instanceof KeyframeAnimation fallback) {
            animation = fallback;
        }
        if (animation == null && MISSING.add(clip.id(false))) {
            ImmersiveBrewing.LOGGER.warn("Immersive Brewing: body clip {} is missing (assets/immersive_brewing/player_animation/); that pose is skipped",
                    clip.id(false));
        }
        return animation;
    }

    /**
     * Poses a player model (a demonstration's brewer, which is no player) at {@code clip}'s frame {@code elapsed} ticks in,
     * looping or holding its last frame. Nothing is registered anywhere. Only reached when playerAnimator runs.
     */
    public static void pose(net.minecraft.client.model.PlayerModel<?> m, BrewerClip playing, double elapsed, boolean reduced) {
        KeyframeAnimation animation = animation(playing, reduced);
        if (animation == null) return;
        double t = Math.max(0, elapsed);
        int tick = (int) Math.floor(t);
        if (playing.loop && playing.length > 0) tick %= playing.length;
        else tick = Math.min(tick, playing.length);
        float delta = (float) (t - Math.floor(t));
        dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer keyframes = new dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer(animation, tick);
        if (!keyframes.isActive()) return;
        keyframes.setupAnim(delta);
        dev.kosmx.playerAnim.impl.animation.AnimationApplier applier = new dev.kosmx.playerAnim.impl.animation.AnimationApplier(keyframes);
        applier.setTickDelta(delta);
        applier.updatePart("head", m.head);
        applier.updatePart("torso", m.body);
        applier.updatePart("rightArm", m.rightArm);
        applier.updatePart("leftArm", m.leftArm);
    }

    /** An accepted effect: a one-shot for the player it names, at the station it happened at. */
    public static void onEffect(StationEffectEvent event) {
        if (!registered || failed || EffectActor.NONE.equals(event.actor())) return;
        String key = event.pos().asLong() + ":" + event.incarnation() + ":" + event.sequence();
        if (!SEEN_SET.add(key)) return;
        SEEN.addLast(key);
        while (SEEN.size() > 256) SEEN_SET.remove(SEEN.removeFirst());
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.isLoaded(event.pos())) return;
        // A stale event (a long-delayed packet) poses nobody.
        if (Math.abs(level.getGameTime() - event.sampleTime()) > 40) return;
        WorkshopKind kind = kindAt(level, event.pos());
        if (kind == null) return;
        if (!(level.getPlayerByUUID(event.actor()) instanceof AbstractClientPlayer player)) return;
        BrewerClip clip = PoseRules.oneShot(kind, event.kind(), event.index(), event.outcome());
        if (clip == null) return;
        Track track = TRACKS.computeIfAbsent(player, p -> new Track());
        track.oneShot = clip;
        track.oneShotAt = event.pos().immutable();
        track.oneShotLeft = PoseRules.duration(clip);
        track.playing = null; // restart even when the same one-shot is already playing
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !registered || failed) return;
        ClientConfig.BodyAnimation setting = ClientConfig.bodyAnimation();
        for (AbstractClientPlayer player : level.players()) {
            Track track = TRACKS.computeIfAbsent(player, p -> new Track());
            update(level, player, track, setting);
        }
    }

    private static void update(ClientLevel level, AbstractClientPlayer player, Track track, ClientConfig.BodyAnimation setting) {
        PoseRules.Hold hold = hold(level, player, track);
        if (track.oneShot != null && --track.oneShotLeft <= 0) track.oneShot = null;
        BrewerClip wanted = track.oneShot != null ? track.oneShot : PoseRules.held(hold);
        if (wanted == null || setting == ClientConfig.BodyAnimation.OFF || incompatible(player)) {
            if (track.playing != null) {
                BrewerLayer layer = layer(player);
                if (layer != null) {
                    if (wanted == null || setting == ClientConfig.BodyAnimation.OFF) layer.stop(FADE);
                    else layer.stopNow();
                }
            }
            track.playing = null;
            if (incompatible(player)) track.oneShot = null;
            return;
        }
        BlockPos at = track.oneShot != null && track.oneShotAt != null ? track.oneShotAt : track.station;
        Vec3 target = at == null ? null : Vec3.atCenterOf(at);
        BrewerLayer layer = layer(player);
        if (layer == null) return;
        if (wanted == track.playing) {
            layer.retarget(target);
            return;
        }
        KeyframeAnimation animation = animation(wanted, setting == ClientConfig.BodyAnimation.REDUCED);
        if (animation == null) return;
        layer.play(wanted, animation, FADE, target);
        track.playing = wanted;
    }

    /** Another action owns the body: riding, swimming, sleeping, gliding, using an item, spectating, dead. */
    private static boolean incompatible(AbstractClientPlayer player) {
        return player.isPassenger() || player.isSwimming() || player.isSleeping() || player.isFallFlying() || player.isUsingItem()
                || !player.isAlive() || player.isSpectator();
    }

    /** The part {@code player} holds at a station near them (the synced lease list), re-checked every tick. */
    @Nullable
    private static PoseRules.Hold hold(ClientLevel level, AbstractClientPlayer player, Track track) {
        UUID id = player.getUUID();
        if (track.station != null) {
            BlockEntity entity = level.isLoaded(track.station) ? level.getBlockEntity(track.station) : null;
            PoseRules.Hold hold = entity instanceof StationBlockEntity station && station.getBlockPos().distToCenterSqr(player.position()) < STATION_RANGE_SQR
                    ? holdAt(station, id) : null;
            if (hold != null) return hold;
            track.station = null;
        }
        if (track.rescan-- > 0) return null;
        track.rescan = RESCAN_TICKS;
        ChunkPos centre = player.chunkPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(centre.x + dx, centre.z + dz, false);
                if (chunk == null) continue;
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof StationBlockEntity station) || station.getBlockPos().distToCenterSqr(player.position()) >= STATION_RANGE_SQR) continue;
                    PoseRules.Hold hold = holdAt(station, id);
                    if (hold != null) {
                        track.station = station.getBlockPos().immutable();
                        track.rescan = 0;
                        return hold;
                    }
                }
            }
        }
        return null;
    }

    /** The first part this player holds at {@code station} (the paddle or a tool before a carried object), or null. */
    @Nullable
    static PoseRules.Hold holdAt(StationBlockEntity station, UUID player) {
        CompoundTag snapshot = station.workshopView();
        ListTag held = snapshot.getList("held", Tag.TAG_COMPOUND);
        PoseRules.Hold best = null;
        for (int i = 0; i < held.size(); i++) {
            CompoundTag h = held.getCompound(i);
            if (!h.hasUUID("id") || !h.getUUID("id").equals(player)) continue;
            int part = h.getByte("part");
            PoseRules.Hold hold = new PoseRules.Hold(station.workshopKind(), part, h.getBoolean("contact"), h.getBoolean("deep"),
                    h.getBoolean("carry") || station.workshopKind() == WorkshopKind.KETTLE && (part >= WorkshopParts.K_RACK && part < WorkshopParts.K_TRAY));
            if (best == null || !hold.carry()) best = hold;
        }
        return best;
    }

    @Nullable
    private static WorkshopKind kindAt(ClientLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof StationBlockEntity station) return station.workshopKind();
        if (be instanceof ApothecaryRackBlockEntity) return WorkshopKind.RACK;
        return null;
    }

    /** A resource reload: missing clips are reported again. */
    public static void reload() {
        MISSING.clear();
    }

    /** Leaving a world: every layer of ours stops, nothing about any player is kept. */
    public static void reset() {
        for (Map.Entry<AbstractClientPlayer, Track> entry : TRACKS.entrySet()) {
            if (entry.getValue().playing == null) continue;
            BrewerLayer layer = layer(entry.getKey());
            if (layer != null) layer.stopNow();
        }
        TRACKS.clear();
        SEEN.clear();
        SEEN_SET.clear();
    }

    /** Whether our layer is moving {@code player}'s body now. */
    public static boolean posing(AbstractClientPlayer player) {
        Track track = TRACKS.get(player);
        return track != null && track.playing != null;
    }

    /** The clip our layer plays on {@code player} now, or null (smoke tests, diagnostics). */
    @Nullable
    public static BrewerClip playing(AbstractClientPlayer player) {
        Track track = TRACKS.get(player);
        return track == null ? null : track.playing;
    }

    private BrewerPoses() {}
}
