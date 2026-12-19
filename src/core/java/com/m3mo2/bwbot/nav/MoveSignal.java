package com.m3mo2.bwbot.nav;

/**
 * Pure movement decision: turns position/heading/step into key booleans and an aim target. No Minecraft classes,
 * so the heading gate, lookahead, bridge and sprint rules are tested headlessly.
 */
public final class MoveSignal {
    public final boolean forward;
    public final boolean back;
    public final boolean left;
    public final boolean right;
    public final boolean jump;
    public final boolean sprint;
    public final boolean sneak;
    public final boolean arrived;
    public final float targetYaw;
    public final float targetPitch;

    private MoveSignal(boolean forward, boolean back, boolean left, boolean right, boolean jump,
                       boolean sprint, boolean sneak, boolean arrived, float targetYaw, float targetPitch) {
        this.forward = forward;
        this.back = back;
        this.left = left;
        this.right = right;
        this.jump = jump;
        this.sprint = sprint;
        this.sneak = sneak;
        this.arrived = arrived;
        this.targetYaw = targetYaw;
        this.targetPitch = targetPitch;
    }

    public static MoveSignal decide(double x, double y, double z, float yaw, float pitch, Step node, Step next,
                                    boolean onGround, boolean stuck, boolean hasBlocks) {
        if (node == null) {
            return new MoveSignal(false, false, false, false, false, false, false, true, yaw, 0.0F);
        }

        double nodeX = node.x + 0.5D;
        double nodeZ = node.z + 0.5D;
        double dx = nodeX - x;
        double dz = nodeZ - z;
        double nodeDistance = Math.sqrt(dx * dx + dz * dz);
        boolean arrived = nodeDistance <= 0.85D && Math.abs(y - node.y) <= 1.0D;

        double aimX = nodeX;
        double aimZ = nodeZ;
        if (next != null && nodeDistance <= 1.3D) {
            aimX = next.x + 0.5D;
            aimZ = next.z + 0.5D;
        }
        double aimDx = aimX - x;
        double aimDz = aimZ - z;
        float targetYaw = yaw;
        if (aimDx * aimDx + aimDz * aimDz > 1.0E-9D) {
            targetYaw = (float) (Math.atan2(aimDz, aimDx) * 180.0D / Math.PI) - 90.0F;
        }
        float yawError = wrapYaw(targetYaw - yaw);
        float absError = Math.abs(yawError);

        float targetPitch = (node.kind == Step.Kind.DROP || node.kind == Step.Kind.BRIDGE) ? 15.0F : 0.0F;

        boolean forward = false;
        boolean back = false;
        boolean left = false;
        boolean right = false;
        boolean jump = false;
        boolean sprint = false;
        boolean sneak = node.kind == Step.Kind.BRIDGE;

        if (!arrived) {
            if (absError <= 20.0F) {
                forward = true;
            } else if (absError > 60.0F) {
                if (yawError < 0.0F) {
                    left = true;
                } else {
                    right = true;
                }
            }
            if (node.kind == Step.Kind.BRIDGE && !hasBlocks) {
                forward = false;
            }
            if (onGround && absError <= 15.0F && nodeDistance > 4.0D) {
                sprint = true;
            }
            if ((node.kind == Step.Kind.JUMP_UP || stuck) && absError <= 30.0F) {
                jump = true;
            }
        }
        return new MoveSignal(forward, back, left, right, jump, sprint, sneak, arrived, targetYaw, targetPitch);
    }

    public static float wrapYaw(float yaw) {
        while (yaw <= -180.0F) yaw += 360.0F;
        while (yaw > 180.0F) yaw -= 360.0F;
        return yaw;
    }
}
