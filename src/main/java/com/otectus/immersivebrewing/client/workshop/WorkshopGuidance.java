package com.otectus.immersivebrewing.client.workshop;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.blockentity.KettleSetupService;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import com.otectus.immersivebrewing.workshop.WorkshopParts;
import com.otectus.immersivebrewing.workshop.WorkshopText;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The one useful next action (§6.1, Guided level): read from the material's own cue or the recipe page, said in a
 * few words and placed at the part it concerns. Never a dashboard: one hint at a time, and none at the Minimal level
 * (where the apparatus, the hovered part's label and refusals carry the work). {@link #urgent} survives Minimal.
 */
public final class WorkshopGuidance {
    /** The hint, or null when the apparatus says enough by itself. */
    @Nullable
    public static Component hint(WorkshopTargets.View v, ClientWorkshop.Hand hand) {
        if (v.sealed() || v.state() == JobState.RECOVERY || v.legacy()) return null;
        if (hand.carried() >= 0) return Component.translatable("workshop.immersive_brewing.guide.tip_over_mouth");
        return switch (v.kind()) {
            case KETTLE -> kettle(v);
            case MORTAR -> mortar(v);
            case ALEMBIC -> alembic(v);
            case RACK -> null;
        };
    }

    @Nullable
    private static Component kettle(WorkshopTargets.View v) {
        CompoundTag k = v.kettle();
        if (k.contains("cue")) {
            KettleProcess.Stage stage = kettleStage(k);
            if (stage == KettleProcess.Stage.RESTING) {
                String blocker = k.getString("restBlocker");
                if ("heat".equals(blocker)) return Component.translatable("workshop.immersive_brewing.guide.rest_heat");
                if ("circulation".equals(blocker)) return Component.translatable("workshop.immersive_brewing.guide.rest_motion");
                if ("trouble".equals(blocker)) return Component.translatable("workshop.immersive_brewing.guide.rest_trouble");
                int reqTicks = Math.max(20, k.contains("restTicksReq", Tag.TAG_ANY_NUMERIC) ? k.getShort("restTicksReq") : 60);
                double earnedSec = (k.getByte("rest") / 100.0) * (reqTicks / 20.0);
                double reqSec = reqTicks / 20.0;
                return Component.translatable("cue.immersive_brewing.kettle.resting")
                        .append(Component.literal(String.format(Locale.ROOT, " (%.1f/%.1fs)", earnedSec, reqSec)));
            }
            Component base = WorkshopText.translatable(k.getString("cue"), k.contains("cueFallback") ? k.getString("cueFallback") : null);
            int steps = k.getByte("steps");
            int doses = k.getByte("doses");
            if ((stage == KettleProcess.Stage.HEATING || stage == KettleProcess.Stage.WAITING_DOSE) && steps > 1
                    && "cue.immersive_brewing.kettle.dose".equals(k.getString("cue"))) {
                return base.copy().append(Component.literal(" (" + Math.min(steps, doses + 1) + "/" + steps + ")"));
            }
            return base;
        }
        if (v.finishing().contains("cue")) return Component.translatable(v.finishing().getString("cue"));
        if (v.state() != null) return null;
        KettleSetupService.Status status = status(v);
        return switch (status) {
            case READY -> v.setup().getBoolean("ready") ? Component.translatable("workshop.immersive_brewing.guide.tip_to_begin") : null;
            case CHOOSE -> Component.translatable("workshop.immersive_brewing.guide.choose_page", v.setup().getByte("pages"));
            case MISSING -> parseSetupProblem(v, "workshop.immersive_brewing.guide.missing");
            case PROBLEM -> parseSetupProblem(v, "workshop.immersive_brewing.guide.mixed");
            case NEED_BOTTLES -> Component.translatable("workshop.immersive_brewing.guide.need_bottles");
            case NEED_INGREDIENTS -> Component.translatable("workshop.immersive_brewing.guide.need_ingredients");
            case UNSUPPORTED -> Component.translatable("workshop.immersive_brewing.setup.unsupported");
            case COLLECT -> Component.translatable("workshop.immersive_brewing.guide.collect");
            case EMPTY -> Component.translatable("workshop.immersive_brewing.guide.empty");
            case BUSY -> null;
        };
    }

    @Nullable
    private static Component mortar(WorkshopTargets.View v) {
        CompoundTag m = v.mortar();
        if (!m.contains("cue")) return null;
        if (m.getBoolean("usable") && v.snapshot().contains("freeShelf", Tag.TAG_ANY_NUMERIC) && v.snapshot().getByte("freeShelf") <= 0) {
            return Component.translatable("workshop.immersive_brewing.guide.clear_slot");
        }
        return Component.translatable(m.getString("cue"));
    }

    @Nullable
    private static Component alembic(WorkshopTargets.View v) {
        CompoundTag a = v.alembic();
        if (a.contains("cue")) {
            String stalled = a.getString("stalled");
            if ("clamp".equals(stalled)) return Component.translatable("cue.immersive_brewing.alembic.clamp");
            if ("burner".equals(stalled)) return Component.translatable("cue.immersive_brewing.alembic.heat");
            if ("coolant_valve".equals(stalled)) return Component.translatable("cue.immersive_brewing.alembic.coolant");
            return Component.translatable(a.getString("cue"));
        }
        if (v.state() == null && v.snapshot().contains("previewIn")) {
            return Component.translatable("workshop.immersive_brewing.guide.charge");
        }
        return null;
    }

    /** The part a hint or urgent recovery state concerns (anchored by actual part ID, never by fragile suffix matching). */
    public static int anchor(WorkshopTargets.View v, ClientWorkshop.Hand hand) {
        if (v.state() == JobState.RECOVERY) {
            return recoveryAnchor(v);
        }
        if (v.sealed()) {
            return switch (v.kind()) {
                case KETTLE -> WorkshopParts.K_LID;
                case MORTAR -> WorkshopParts.M_BOWL;
                case ALEMBIC -> WorkshopParts.A_CLAMP;
                case RACK -> 0;
            };
        }
        if (hand.carried() >= 0) return v.kind() == WorkshopKind.KETTLE ? WorkshopParts.K_VESSEL : 0;
        switch (v.kind()) {
            case KETTLE -> {
                CompoundTag k = v.kettle();
                if (k.contains("stage")) {
                    KettleProcess.Stage stage = kettleStage(k);
                    return switch (stage) {
                        case CHARGING -> firstStaged(k);
                        case HEATING, WAITING_DOSE -> k.getByte("temp") < k.getByte("workLow")
                                ? WorkshopParts.K_BURNER
                                : WorkshopParts.K_CUP + Math.max(0, Math.min(WorkshopParts.MAX_CUPS - 1, k.getByte("doses")));
                        case REACTING -> {
                            int temp = k.getByte("temp");
                            int workHigh = k.getByte("workHigh");
                            int idealLow = k.getByte("idealLow");
                            int mix = k.getByte("mix");
                            int heatTrouble = k.getByte("heatTrouble");
                            if (temp < 20 || temp > workHigh) yield WorkshopParts.K_BURNER;
                            if (mix > 35 || heatTrouble > 35) yield heatTrouble > mix ? WorkshopParts.K_BURNER : WorkshopParts.K_VESSEL;
                            if (k.getByte("undissolved") > 30) yield WorkshopParts.K_VESSEL;
                            if (temp < idealLow) yield WorkshopParts.K_BURNER;
                            yield WorkshopParts.K_VESSEL;
                        }
                        case RESTING -> "heat".equals(k.getString("restBlocker")) ? WorkshopParts.K_BURNER : WorkshopParts.K_VESSEL;
                        case READY -> hasReadyPortion(k) ? WorkshopParts.K_SPOUT : WorkshopParts.K_VESSEL;
                    };
                }
                if (v.finishing().contains("cue")) {
                    return v.finishing().getByte("doses") < v.finishing().getByte("steps")
                            ? WorkshopParts.K_CUP + Math.max(0, Math.min(WorkshopParts.MAX_CUPS - 1, v.finishing().getByte("doses")))
                            : WorkshopParts.K_LID;
                }
                if (v.state() != null) return WorkshopParts.K_VESSEL;
                return switch (status(v)) {
                    case READY -> WorkshopParts.K_RACK + firstBottle(v);
                    case CHOOSE, UNSUPPORTED -> WorkshopParts.K_BOOK;
                    case MISSING -> firstGhost(v);
                    case PROBLEM -> WorkshopParts.K_RACK + firstOffendingBottle(v);
                    case COLLECT -> WorkshopParts.K_RACK + firstFinishedBottle(v);
                    case NEED_INGREDIENTS -> WorkshopParts.K_TRAY;
                    case NEED_BOTTLES -> firstGhostOr(v, WorkshopParts.K_RACK);
                    case BUSY -> WorkshopParts.K_VESSEL;
                    case EMPTY -> WorkshopParts.K_RACK;
                };
            }
            case MORTAR -> {
                CompoundTag m = v.mortar();
                if (m.getBoolean("usable")) {
                    if (v.snapshot().contains("freeShelf", Tag.TAG_ANY_NUMERIC) && v.snapshot().getByte("freeShelf") <= 0) {
                        return WorkshopParts.M_SHELF;
                    }
                    return WorkshopParts.M_CUP;
                }
                if (m.getByte("clump") > 30) return WorkshopParts.M_SCRAPER;
                return WorkshopParts.M_BOWL;
            }
            case ALEMBIC -> {
                if (v.state() == null) return WorkshopParts.A_CHARGE;
                CompoundTag a = v.alembic();
                String stalled = a.getString("stalled");
                if ("clamp".equals(stalled)) return WorkshopParts.A_CLAMP;
                if ("burner".equals(stalled) || "warming".equals(stalled)) return WorkshopParts.A_BURNER;
                if ("coolant_valve".equals(stalled)) return WorkshopParts.A_VALVE;
                String cue = a.getString("cue");
                if (cue.contains("clamp")) return WorkshopParts.A_CLAMP;
                if (cue.contains("cool")) return WorkshopParts.A_VALVE;
                if (cue.contains("heat") || cue.contains("warm")) return WorkshopParts.A_BURNER;
                return WorkshopParts.A_DIVERTER;
            }
            default -> {
                return 0;
            }
        }
    }

    /** What must never be missed: danger to the player, held recovery with exact remedy, sealed batch, legacy batch, or carried object. */
    @Nullable
    public static Component urgent(WorkshopTargets.View v) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            if (player.isOnFire()) return Component.translatable("workshop.immersive_brewing.urgent.fire");
            if (player.getAirSupply() < player.getMaxAirSupply() * 0.4) return Component.translatable("workshop.immersive_brewing.urgent.air");
            if (player.getHealth() <= player.getMaxHealth() * 0.3F) return Component.translatable("workshop.immersive_brewing.urgent.health");
        }
        if (v.state() == JobState.RECOVERY) {
            String reason = v.snapshot().getString("recoveryReason");
            if (!reason.isEmpty()) {
                return Component.translatable("notice.immersive_brewing.held", Component.translatable(reason));
            }
            return Component.translatable("cue.immersive_brewing.held");
        }
        if (v.sealed()) return Component.translatable("cue.immersive_brewing.sealed");
        if (v.legacy()) return Component.translatable("cue.immersive_brewing.legacy");
        return null;
    }

    static KettleSetupService.Status status(WorkshopTargets.View v) {
        var all = KettleSetupService.Status.values();
        return all[Math.max(0, Math.min(all.length - 1, v.setup().getByte("status")))];
    }

    private static KettleProcess.Stage kettleStage(CompoundTag k) {
        KettleProcess.Stage[] values = KettleProcess.Stage.values();
        return values[Math.max(0, Math.min(values.length - 1, k.getByte("stage")))];
    }

    private static boolean hasReadyPortion(CompoundTag k) {
        for (byte b : k.getByteArray("portions")) {
            if (b == KettleProcess.Portion.READY.ordinal()) return true;
        }
        return false;
    }

    private static Component parseSetupProblem(WorkshopTargets.View v, String fallbackKey) {
        if (v.setup().contains("problem")) {
            try {
                Component parsed = Component.Serializer.fromJson(v.setup().getString("problem"), LedgerCodec.defaultRegistries());
                if (parsed != null && !parsed.getString().isBlank()) return parsed;
            } catch (RuntimeException ignored) {
                // Fall back to safe localized message.
            }
        }
        return Component.translatable(fallbackKey);
    }

    private static int recoveryAnchor(WorkshopTargets.View v) {
        CompoundTag snap = v.snapshot();
        int slot = snap.contains("blockingSlot", Tag.TAG_ANY_NUMERIC) ? snap.getInt("blockingSlot") : -1;
        return switch (v.kind()) {
            case KETTLE -> {
                if (slot >= BrewersKettleBlockEntity.RACK && slot < BrewersKettleBlockEntity.RACK + BrewersKettleBlockEntity.RACK_SIZE) {
                    yield WorkshopParts.K_RACK + (slot - BrewersKettleBlockEntity.RACK);
                }
                if (slot >= BrewersKettleBlockEntity.BYPRODUCT && slot < BrewersKettleBlockEntity.BYPRODUCT + BrewersKettleBlockEntity.BYPRODUCT_SIZE) {
                    yield WorkshopParts.K_BYPRODUCTS;
                }
                yield WorkshopParts.K_VESSEL;
            }
            case MORTAR -> slot >= ApothecaryMortarBlockEntity.OUTPUT ? WorkshopParts.M_SHELF : WorkshopParts.M_BOWL;
            case ALEMBIC -> slot >= com.otectus.immersivebrewing.blockentity.AlembicBlockEntity.OUTPUT ? WorkshopParts.A_RECEIVER : WorkshopParts.A_CHARGE;
            case RACK -> 0;
        };
    }

    private static int firstStaged(CompoundTag k) {
        byte[] slots = k.getByteArray("slots"), portions = k.getByteArray("portions");
        for (int i = 0; i < Math.min(slots.length, portions.length); i++) {
            if (portions[i] == KettleProcess.Portion.STAGED.ordinal()) return WorkshopParts.K_RACK + slots[i];
        }
        return WorkshopParts.K_VESSEL;
    }

    private static int firstBottle(WorkshopTargets.View v) {
        if (v.be() instanceof BrewersKettleBlockEntity kettle) {
            for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
                if (!kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i).isEmpty()) return i;
            }
        }
        return 0;
    }

    private static int firstFinishedBottle(WorkshopTargets.View v) {
        if (v.be() instanceof BrewersKettleBlockEntity kettle) {
            for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
                if (kettle.finishedAt(BrewersKettleBlockEntity.RACK + i)
                        && !kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i).isEmpty()) return i;
            }
        }
        return firstBottle(v);
    }

    /** First rack slot with an empty glass bottle, finished bottle, or bottle differing from the first valid bottle. */
    private static int firstOffendingBottle(WorkshopTargets.View v) {
        if (!(v.be() instanceof BrewersKettleBlockEntity kettle)) return 0;
        ItemStack first = ItemStack.EMPTY;
        boolean firstUnreadable = false;
        for (int i = 0; i < BrewersKettleBlockEntity.RACK_SIZE; i++) {
            ItemStack stack = kettle.inventory().getStackInSlot(BrewersKettleBlockEntity.RACK + i);
            if (stack.isEmpty()) continue;
            if (stack.is(Items.GLASS_BOTTLE) || kettle.finishedAt(BrewersKettleBlockEntity.RACK + i)) return i;
            if (first.isEmpty()) {
                first = stack;
                firstUnreadable = BrewingMetadata.hasUnreadableCompound(stack);
            } else if (!PotionContentsService.sameCanonical(first, stack)
                    || BrewingMetadata.hasUnreadableCompound(stack) != firstUnreadable) {
                return i;
            }
        }
        return firstBottle(v);
    }

    private static int firstGhost(WorkshopTargets.View v) {
        return firstGhostOr(v, WorkshopParts.K_BOOK);
    }

    private static int firstGhostOr(WorkshopTargets.View v, int fallback) {
        var ghosts = v.setup().getList("ghosts", Tag.TAG_COMPOUND);
        return ghosts.isEmpty() ? fallback : ghosts.getCompound(0).getByte("part");
    }

    private WorkshopGuidance() {}
}
