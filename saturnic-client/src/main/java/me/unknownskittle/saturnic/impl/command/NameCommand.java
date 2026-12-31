package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;
import static me.unknownskittle.saturnic.Saturnic.DISPLAY_NAME;

@RegisterCommand
public class NameCommand extends Command {

    public NameCommand() {
        super("name");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute("set", new CommandArgument[] {new CommandArgument.StringArg("name", 1, 24)}
                )
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        String newName = (String) args[0];

        DISPLAY_NAME = newName;
        CONFIG_SERVICE.saveName(newName);

        CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Name set to: {global}" + newName + "{gray}."));
    }
}
