package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;
import me.unknownskittle.saturnic.impl.gui.screen.AnarchyModDownloadScreen;

import static me.unknownskittle.saturnic.api.SaturnicApi.MC;

@RegisterCommand
public class AnarchyModCommand extends Command {
    public AnarchyModCommand() {
        super("anarchymod");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[]{new CommandRoute(null)};
    }

    @Override
    public void execute(String route, Object[] args) {
        MC.setScreen(new AnarchyModDownloadScreen());
    }
}
