package com.otectus.immersivebrewing.client.workshop.host;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.workshop.WorkshopCamera;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.integration.diegesis.BrewingStations;
import com.otectus.immersivebrewing.workshop.CameraFit;
import com.otectus.immersivebrewing.workshop.StationSceneOptions;
import com.otectus.immersivebrewing.workshop.WorkshopGeometry;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.scene.CameraRig;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.io.Reader;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The four stations' Diegesis scenes (ADR-6). Authored in the library's scene format under
 * {@code assets/immersive_brewing/diegesis/stations/<station>.json}, and registered as code scenes with
 * {@link StationSceneOptions} laid over them: at every resource reload and whenever a session ends with the authored shot, and
 * just before a session starts with the shot Brewing's obstruction-aware fit chose for that station, facing and window. The
 * library binds a station's scene when the station appears on this client, so the shot last registered is remembered for the
 * sessions at stations that were already shown ({@link DiegesisClientHost}). A missing or malformed file logs one error and the
 * station gets a minimal scene: framing never depends on a resource being right, and nothing in a scene changes what the server
 * accepts.
 */
public final class StationScenes extends SimplePreparableReloadListener<Map<WorkshopKind, JsonObject>> {
    public static final StationScenes INSTANCE = new StationScenes();
    private static final String DIR = "diegesis/stations/", COMPLETE_DIR = "diegesis/scenes/";
    private Map<WorkshopKind, JsonObject> authored = Map.of();
    /** The shot of each station's scene as last registered: what the library binds to a station that appears from now on. */
    private final Map<WorkshopKind, StationSceneOptions.Bound> registered = new EnumMap<>(WorkshopKind.class);
    /** Stations for which a resource pack places a complete scene, which the library prefers. */
    private Set<WorkshopKind> complete = Set.of();

    @Override
    protected Map<WorkshopKind, JsonObject> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<WorkshopKind, JsonObject> out = new EnumMap<>(WorkshopKind.class);
        for (var entry : BrewingStations.types().entrySet()) {
            ResourceLocation station = entry.getValue().id();
            ResourceLocation file = new ResourceLocation(station.getNamespace(), DIR + station.getPath() + ".json");
            manager.getResource(file).ifPresentOrElse(resource -> {
                try (Reader reader = resource.openAsReader()) {
                    out.put(entry.getKey(), JsonParser.parseReader(reader).getAsJsonObject());
                } catch (Exception e) {
                    ImmersiveBrewing.LOGGER.error("Immersive Brewing: could not read the station scene {}; a plain scene is used", file, e);
                }
            }, () -> ImmersiveBrewing.LOGGER.error("Immersive Brewing: the station scene {} is missing; a plain scene is used", file));
        }
        return out;
    }

    @Override
    protected void apply(Map<WorkshopKind, JsonObject> loaded, ResourceManager manager, ProfilerFiller profiler) {
        authored = loaded;
        Set<WorkshopKind> own = EnumSet.noneOf(WorkshopKind.class);
        BrewingStations.types().forEach((kind, type) -> {
            if (manager.getResource(new ResourceLocation(type.id().getNamespace(), COMPLETE_DIR + type.id().getPath() + ".json")).isPresent()) own.add(kind);
        });
        complete = own;
        for (WorkshopKind kind : WorkshopKind.values()) register(kind, defaults());
    }

    /** The player's options with the authored shots. */
    static StationSceneOptions.Options defaults() {
        double seconds = ClientConfig.get(ClientConfig.CAMERA_SECONDS);
        return new StationSceneOptions.Options(seconds, seconds, null, null, 16.0 / 9.0);
    }

    /** The shot a station of this kind that appears now is bound to, or null when its scene could not be built. */
    @Nullable
    StationSceneOptions.Bound registered(WorkshopKind kind) {
        return registered.get(kind);
    }

    /** Whether a resource pack's complete scene frames stations of this kind instead of Brewing's fit. */
    boolean framesItself(WorkshopKind kind) {
        return complete.contains(kind);
    }

    /** Registers {@code kind}'s scene with {@code options}; false when it could not be built (the native host is used). */
    boolean register(WorkshopKind kind, StationSceneOptions.Options options) {
        var type = BrewingStations.type(kind);
        if (type == null) return false;
        JsonObject json = authored.get(kind);
        JsonObject scene = StationSceneOptions.apply(json == null ? new JsonObject() : json.deepCopy(), options);
        var result = SceneDefinition.CODEC.parse(JsonOps.INSTANCE, scene);
        if (result.error().isPresent() || result.result().isEmpty()) {
            ImmersiveBrewing.LOGGER.error("Immersive Brewing: the station scene of {} is broken ({}); the native host presents it",
                    type.id(), result.error().map(e -> e.message()).orElse("no result"));
            return false;
        }
        SceneDefinition definition = result.result().get();
        DiegesisClient.registerScene(type.id(), definition);
        CameraRig camera = definition.camera();
        registered.put(kind, new StationSceneOptions.Bound(new StationSceneOptions.Shot(point(camera.position()), point(camera.target()), camera.fov()),
                camera.keepWidth()));
        return true;
    }

    private static double[] point(Vector3fc v) {
        return new double[] {v.x(), v.y(), v.z()};
    }

    /** The options for one session: Brewing's fitted shots in this station's pixels, reached by a cut where the way is not clear. */
    static StationSceneOptions.Options options(BlockPos pos, Direction facing, WorkshopCamera.Framing framing, double aspect) {
        double seconds = ClientConfig.get(ClientConfig.CAMERA_SECONDS);
        return new StationSceneOptions.Options(framing.cut() ? 0 : seconds, seconds, shot(pos, facing, framing.working()),
                framing.close() == null ? shot(pos, facing, framing.working()) : shot(pos, facing, framing.close()), aspect);
    }

    /** A world pose as a station-pixel shot: where the camera is and the point it looks at. */
    static StationSceneOptions.Shot shot(BlockPos pos, Direction facing, CameraFit.Pose pose) {
        double yaw = Math.toRadians(pose.yaw()), pitch = Math.toRadians(pose.pitch());
        Vec3 look = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        double distance = pose.distance() > 0.05 ? pose.distance() : 1.5;
        Vec3 eye = WorkshopGeometry.toModel(pos, facing, pose.position());
        Vec3 target = WorkshopGeometry.toModel(pos, facing, pose.position().add(look.scale(distance)));
        return new StationSceneOptions.Shot(new double[] {eye.x, eye.y, eye.z}, new double[] {target.x, target.y, target.z},
                Mth.clamp(pose.fov(), 1, 170));
    }

    private StationScenes() {}
}
