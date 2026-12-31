package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;
import me.unknownskittle.saturnic.mixininterface.ISimpleOption;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class GammaCommand extends Command {

    public GammaCommand() {
        super("gamma");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute(null, new CommandArgument.IntArg("value", 0, 420))
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        int newGamma = (int) args[0];

        ((ISimpleOption) (Object) MC.options.gamma()).setValue((double) newGamma);

        CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Gamma set to: {global}" + newGamma + "{gray}."));
    }
}
