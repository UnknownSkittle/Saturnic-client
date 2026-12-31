package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.core.config.ConfigMode;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class LoadConfigCommand extends Command {

    public LoadConfigCommand() {
        super("loadconfig");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {

                new CommandRoute("default", new CommandArgument[] {new CommandArgument.ConfigNameArg("configName")}),

                new CommandRoute("mode", new CommandArgument[] {new CommandArgument.ConfigNameArg("configName"), new CommandArgument.ActionArg("mode", "all", "settings", "keybind", "color")})
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        String configName = args[0].toString();

        String modeArg = "all";
        if ("mode".equals(route)) {
            modeArg = args[1].toString();
        }

        ConfigMode mode = ConfigMode.valueOf(modeArg.toUpperCase());

        try {
            CONFIG_SERVICE.loadConfig(configName, mode);

            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Config {global}" + configName + "{gray} loaded with mode {global}" + mode.name().toLowerCase() + "{gray}."));

        } catch (Exception e) {
            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Failed to load config {global}" + configName + "{gray}: {r}" + e.getMessage() + "{gray}."));
        }
    }
}
