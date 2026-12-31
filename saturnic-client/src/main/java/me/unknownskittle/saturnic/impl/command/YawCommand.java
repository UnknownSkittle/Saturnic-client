package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class YawCommand extends Command {

    public YawCommand() {
        super("yaw");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[]{new CommandRoute(null, new CommandArgument[]{new CommandArgument.DoubleArg("value", -180, 180)})
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        double yawDouble = (double) args[0];
        float yaw = (float) yawDouble;

        if (MC.player == null) return;
        MC.player.setYRot(yaw);
        CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Yaw set to: {global}" + yaw + "{gray}."));
    }
}
