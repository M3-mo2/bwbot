package com.m3mo2.bwbot.nav;

public final class MoveSignalSelfTest {
    private static int failures;

    private static void check(String what, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS  " + what);
        } else {
            failures++;
            System.out.println("FAIL  " + what + (detail == null ? "" : ": " + detail));
        }
    }

    public static int run() {
        failures = 0;
        Step node = new Step(Step.Kind.WALK, 5, 64, 0);
        // Bot at x=0.5,z=0.5 looking at the node: target yaw is -90 (east/+X).
        MoveSignal aligned = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, node, null, true, false, false);
        check("aligned heading presses forward", aligned.forward && !aligned.left && !aligned.right,
                "forward=" + aligned.forward + " left=" + aligned.left + " right=" + aligned.right);

        MoveSignal off21 = MoveSignal.decide(0.5, 64, 0.5, -112f, 0f, node, null, true, false, false);
        check("no forward when yaw error > 20", !off21.forward && !off21.left && !off21.right,
                "forward=" + off21.forward + " yawErr=22");

        MoveSignal off45 = MoveSignal.decide(0.5, 64, 0.5, -135f, 0f, node, null, true, false, false);
        check("20..60 deg turns without strafing", !off45.forward && !off45.left && !off45.right,
                "forward=" + off45.forward + " left=" + off45.left + " right=" + off45.right);

        MoveSignal off75Right = MoveSignal.decide(0.5, 64, 0.5, -165f, 0f, node, null, true, false, false);
        MoveSignal off75Left = MoveSignal.decide(0.5, 64, 0.5, -15f, 0f, node, null, true, false, false);
        check("strafes when yaw error > 60",
                !off75Right.forward && off75Right.right && !off75Right.left
                        && !off75Left.forward && off75Left.left && !off75Left.right,
                "right: right=" + off75Right.right + " left=" + off75Left.left);

        // Within 1.3 of node (5,64,0): at (4.6,64,0.5) distance 0.9; next is (5,64,1),
        // so the lookahead aims at (5.5,1.5), about -42 deg instead of -90 deg.
        Step next = new Step(Step.Kind.WALK, 5, 64, 1);
        MoveSignal look = MoveSignal.decide(4.6, 64, 0.5, -90f, 0f, node, next, true, false, false);
        MoveSignal far = MoveSignal.decide(3.6, 64, 0.5, -90f, 0f, node, next, true, false, false);
        check("lookahead picks next within 1.3",
                Math.abs(MoveSignal.wrapYaw(look.targetYaw + 42f)) <= 2.0F
                        && Math.abs(MoveSignal.wrapYaw(far.targetYaw + 90f)) <= 1.0F,
                "look=" + look.targetYaw + " far=" + far.targetYaw);

        MoveSignal arrived = MoveSignal.decide(5.3, 64, 0.5, -90f, 0f, node, null, true, false, false);
        MoveSignal notArrived = MoveSignal.decide(5.3, 66, 0.5, -90f, 0f, node, null, true, false, false);
        check("arrived at 0.8 horizontally and |dy| <= 1",
                arrived.arrived && !arrived.forward && !notArrived.arrived,
                "arrived=" + arrived.arrived + " notArrived=" + notArrived.arrived);

        Step bridge = new Step(Step.Kind.BRIDGE, 5, 64, 0);
        MoveSignal bridgeNoBlocks = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, bridge, null, true, false, false);
        MoveSignal bridgeBlocks = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, bridge, null, true, false, true);
        check("BRIDGE requires sneak and hasBlocks",
                bridgeNoBlocks.sneak && !bridgeNoBlocks.forward
                        && bridgeBlocks.sneak && bridgeBlocks.forward
                        && bridgeBlocks.targetPitch >= 10f && bridgeBlocks.targetPitch <= 25f,
                "noBlocks: sneak=" + bridgeNoBlocks.sneak + " forward=" + bridgeNoBlocks.forward
                        + " blocks: sneak=" + bridgeBlocks.sneak + " forward=" + bridgeBlocks.forward);

        MoveSignal sprintFar = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, node, null, true, false, false);
        MoveSignal sprintOff = MoveSignal.decide(0.5, 64, 0.5, -106f, 0f, node, null, true, false, false);
        MoveSignal sprintAir = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, node, null, false, false, false);
        Step near = new Step(Step.Kind.WALK, 3, 64, 0);
        MoveSignal sprintNear = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, near, null, true, false, false);
        check("sprint gate: onGround, yaw <= 15, distance > 4",
                sprintFar.sprint && !sprintOff.sprint && !sprintAir.sprint && !sprintNear.sprint,
                "far=" + sprintFar.sprint + " off=" + sprintOff.sprint
                        + " air=" + sprintAir.sprint + " near=" + sprintNear.sprint);

        Step jumpUp = new Step(Step.Kind.JUMP_UP, 5, 64, 0);
        MoveSignal jumpOk = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, jumpUp, null, true, false, false);
        MoveSignal jumpTurn = MoveSignal.decide(0.5, 64, 0.5, -125f, 0f, jumpUp, null, true, false, false);
        MoveSignal stuckJump = MoveSignal.decide(0.5, 64, 0.5, -90f, 0f, node, null, true, true, false);
        check("jump only for JUMP_UP or stuck, never yaw error > 30",
                jumpOk.jump && !jumpTurn.jump && stuckJump.jump,
                "ok=" + jumpOk.jump + " turn=" + jumpTurn.jump + " stuck=" + stuckJump.jump);

        return failures;
    }

    public static void main(String[] args) {
        int failed = run();
        if (failed > 0) {
            System.out.println("MOVESIGNAL FAILED " + failed + " check(s)");
            System.exit(1);
        }
        System.out.println("MOVESIGNAL ALL CHECKS PASSED");
    }
}
