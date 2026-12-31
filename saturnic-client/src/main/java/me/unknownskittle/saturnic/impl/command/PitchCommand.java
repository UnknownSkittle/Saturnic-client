package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class PitchCommand extends Command {

    public PitchCommand() {
        super("pitch");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute(null, new CommandArgument[] {new CommandArgument.IntArg("value", -90, 90)})
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        int pitch = (int) args[0];

        if (MC.player != null) {
            MC.player.setXRot(pitch);
            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Pitch set to: {global}" + pitch + "{gray}."));
        }
    }
}
