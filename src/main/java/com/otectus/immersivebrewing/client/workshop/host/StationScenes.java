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

import java.io.Reader;
import java.util.EnumMap;
import java.util.Map;

/**
 * The four stations' Diegesis scenes (ADR-6). Authored in the library's scene format under
 * {@code assets/immersive_brewing/diegesis/stations/<station>.json}, and registered as code scenes with
 * {@link StationSceneOptions} laid over them: at every resource reload with the authored shot, and again just before a
 * session starts with the shot Brewing's obstruction-aware fit chose for that station, facing and window (the library binds a
 * station's scene when its session begins). A missing or malformed file logs one error and the station gets a minimal
 * scene: framing never depends on a resource being right, and nothing in a scene changes what the server accepts.
 */
public final class StationScenes extends SimplePreparableReloadListener<Map<WorkshopKind, JsonObject>> {
    public static final StationScenes INSTANCE = new StationScenes();
    private static final String DIR = "diegesis/stations/";
    private Map<WorkshopKind, JsonObject> authored = Map.of();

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
        for (WorkshopKind kind : WorkshopKind.values()) register(kind, defaults());
    }

    /** The player's options with the authored shots. */
    static StationSceneOptions.Options defaults() {
        return new StationSceneOptions.Options(ClientConfig.get(ClientConfig.CAMERA_SECONDS), null, null, 16.0 / 9.0);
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
        DiegesisClient.registerScene(type.id(), result.result().get());
        return true;
    }

    /** The JSON a station's scene is registered from with these options (tests, diagnostics). */
    @Nullable
    public JsonObject withOptions(WorkshopKind kind, StationSceneOptions.Options options) {
        JsonObject json = authored.get(kind);
        return json == null ? null : StationSceneOptions.apply(json.deepCopy(), options);
    }

    /** The options for one session: Brewing's fitted shots in this station's pixels. */
    static StationSceneOptions.Options options(BlockPos pos, Direction facing, WorkshopCamera.Framing framing, double aspect) {
        return new StationSceneOptions.Options(ClientConfig.get(ClientConfig.CAMERA_SECONDS), shot(pos, facing, framing.working()),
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
