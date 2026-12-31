package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.core.config.ConfigMode;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandArgument;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class SaveConfigCommand extends Command {

    public SaveConfigCommand() {
        super("saveconfig");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute(null, new CommandArgument[] {
                        new CommandArgument.ConfigNameArg("configName"),
                        new CommandArgument.ActionArg("mode", "all", "settings", "keybind", "color") {
                            @Override
                            public boolean isRequired() {
                                return false;
                            }
                        }
                })
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        String configName = args[0].toString();

        String modeArg = args.length > 1 && args[1] != null ? args[1].toString() : "all";
        ConfigMode mode = ConfigMode.valueOf(modeArg.toUpperCase());

        try {
            CONFIG_SERVICE.saveConfig(configName, mode);
            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Config {global}" + configName + "{gray} saved with {global}" + mode.name().toLowerCase() + "{gray}."));
        } catch (Exception e) {
            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Failed to save config {global}" + configName + "{gray}: {global}" + e + "{gray}."));
        }
    }
}
