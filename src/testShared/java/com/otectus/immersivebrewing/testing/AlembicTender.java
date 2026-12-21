package com.otectus.immersivebrewing.testing;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.workshop.AlembicProcess;
import com.otectus.immersivebrewing.workshop.WorkshopAction;
import com.otectus.immersivebrewing.workshop.WorkshopParts;

/**
 * Reference Alembic players acting only through intents: {@link #competent} clamps the still, sets a steady burner and a
 * matched coolant flow and moves the diverter to the receiver exactly while the stream is clear; {@link #sloppy} runs it
 * hot and collects everything. Never shipped.
 */
public final class AlembicTender {
    private final boolean competent;
    private int cooldown;

    private AlembicTender(boolean competent) {
        this.competent = competent;
    }

    public static AlembicTender competent() {
        return new AlembicTender(true);
    }

    public static AlembicTender sloppy() {
        return new AlembicTender(false);
    }

    public void tick(AlembicBlockEntity alembic, WorkshopHand hand) {
        var ledger = alembic.ledger();
        if (ledger == null) return;
        if (ledger.state() != JobState.RUNNING || !ledger.physical()) return;
        AlembicProcess p = alembic.liveProcess();
        if (p == null) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        cooldown = 1;
        // Pick burner and coolant valve steps targeting the setup's actual thermal/coolant bands.
        int targetBurner = 4;
        int targetValve = 2;
        if (competent) {
            double thermalMid = (p.setup().thermalLow() + p.setup().thermalHigh()) * 0.5;
            double[] heatTable = {0.0, 0.40, 0.58, 0.74, 0.90};
            double bestDist = Double.MAX_VALUE;
            targetBurner = 3;
            for (int b = 1; b <= AlembicProcess.BURNER_STEPS; b++) {
                double d = Math.abs(heatTable[b] - thermalMid);
                if (d < bestDist) {
                    bestDist = d;
                    targetBurner = b;
                }
            }
            double expectedVapour = Math.max(0.0, heatTable[targetBurner] - 0.38) * 1.6;
            double desiredCoolant = expectedVapour + (p.setup().coolantLow() + p.setup().coolantHigh()) * 0.5;
            double[] flowTable = {0.0, 0.25, 0.50, 0.75, 1.0};
            double bestFlowDist = Double.MAX_VALUE;
            targetValve = 2;
            for (int v = 1; v <= AlembicProcess.VALVE_STEPS; v++) {
                double d = Math.abs(flowTable[v] - desiredCoolant);
                if (d < bestFlowDist) {
                    bestFlowDist = d;
                    targetValve = v;
                }
            }
        }
        if (!p.clamped()) hand.act(WorkshopParts.A_CLAMP, WorkshopAction.SET_CONTROL, 1);
        else if (p.burner() != targetBurner) hand.act(WorkshopParts.A_BURNER, WorkshopAction.SET_CONTROL, targetBurner);
        else if (p.valve() != targetValve) hand.act(WorkshopParts.A_VALVE, WorkshopAction.SET_CONTROL, targetValve);
        else {
            boolean want = !competent || p.condensate() == AlembicProcess.Condensate.CLEAR;
            if (p.toReceiver() != want) hand.act(WorkshopParts.A_DIVERTER, WorkshopAction.SET_CONTROL, want ? 1 : 0);
            else cooldown = 0;
        }
    }
}
