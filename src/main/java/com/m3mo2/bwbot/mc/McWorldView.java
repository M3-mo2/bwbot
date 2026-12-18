package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.api.WorldView;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

public final class McWorldView implements WorldView {
    private final Minecraft mc;

    public McWorldView(Minecraft mc) {
        this.mc = mc;
    }

    @Override
    public String blockId(int x, int y, int z) {
        World world = mc.theWorld;
        if (world == null) return "air";
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.isBlockLoaded(pos)) return "air";
        IBlockState state = world.getBlockState(pos);
        if (state == null) return "air";
        Block block = state.getBlock();
        if (block == null) return "air";
        Object raw = Block.blockRegistry.getNameForObject(block);
        if (raw == null) return "air";
        String id = String.valueOf(raw);
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    @Override
    public boolean isAir(int x, int y, int z) {
        World world = mc.theWorld;
        if (world == null) return true;
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.isBlockLoaded(pos)) return true;
        return world.isAirBlock(pos);
    }

    @Override
    public boolean canModify(int x, int y, int z) {
        World world = mc.theWorld;
        if (world == null) return true;
        EntityPlayer player = mc.thePlayer;
        if (player == null) return true;
        return world.isBlockModifiable(player, new BlockPos(x, y, z));
    }

    @Override
    public boolean isSolid(int x, int y, int z) {
        World world = mc.theWorld;
        if (world == null) return false;
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.isBlockLoaded(pos)) return false;
        IBlockState state = world.getBlockState(pos);
        if (state == null) return false;
        Block block = state.getBlock();
        return block != null && block.getMaterial().isSolid();
    }
}
