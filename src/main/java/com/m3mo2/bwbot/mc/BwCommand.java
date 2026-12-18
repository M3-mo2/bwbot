package com.m3mo2.bwbot.mc;

import com.m3mo2.bwbot.core.Mission;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class BwCommand implements ICommand {
    private static final Logger LOG = Logger.getLogger("bwbot");
    private static final String MISSION_USAGE =
            "usage: /bw mission auto|gather|defend|rush|get-emerald|bridge-to-mid";

    private final McAdapter adapter;

    public BwCommand(McAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public String getCommandName() {
        return "bw";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/bw <on|off|status|reload|mission>";
    }

    @Override
    public List getCommandAliases() {
        return Collections.emptyList();
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        try {
            String sub = args == null || args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
            if ("on".equals(sub)) {
                adapter.setEnabled(true);
                reply(sender, "[bwbot] enabled=true");
            } else if ("off".equals(sub)) {
                adapter.setEnabled(false);
                reply(sender, "[bwbot] enabled=false");
            } else if ("status".equals(sub)) {
                reply(sender, adapter.statusLine());
            } else if ("reload".equals(sub)) {
                adapter.reloadConfig();
                reply(sender, "[bwbot] config reloaded");
            } else if ("mission".equals(sub)) {
                if (args == null || args.length < 2) {
                    reply(sender, MISSION_USAGE);
                    return;
                }
                Mission mission = Mission.parse(args[1]);
                if (mission == null) {
                    reply(sender, MISSION_USAGE);
                    return;
                }
                adapter.setMission(mission);
                reply(sender, "[bwbot] mission=" + mission.name());
            } else {
                reply(sender, getCommandUsage(sender));
            }
        } catch (Throwable t) {
            try {
                LOG.log(Level.SEVERE, "[bwbot] command failed", t);
            } catch (Throwable ignored) {
            }
            try {
                reply(sender, "[bwbot] command failed");
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return true;
    }

    @Override
    public List addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return Collections.emptyList();
    }

    @Override
    public boolean isUsernameIndex(String[] args, int index) {
        return false;
    }

    @Override
    public int compareTo(Object other) {
        if (other instanceof ICommand) {
            return getCommandName().compareTo(((ICommand) other).getCommandName());
        }
        return 0;
    }

    private static void reply(ICommandSender sender, String text) {
        if (sender == null) return;
        sender.addChatMessage(new ChatComponentText(text));
    }
}
