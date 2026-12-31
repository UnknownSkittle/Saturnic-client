package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.mixininterface.ISimpleOption;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class FovCommand extends Command {

    public FovCommand() {
        super("fov");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute(null, new CommandArgument.IntArg("value", 0, 162))
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        int newFov = (int) args[0];

        ((ISimpleOption) (Object) MC.options.fov()).setValue(newFov);

        CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}FOV set to: {global}" + newFov + "{gray}."));
    }
}
