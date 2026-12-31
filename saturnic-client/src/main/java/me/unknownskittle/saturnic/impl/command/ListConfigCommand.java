package me.unknownskittle.saturnic.impl.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.model.command.CommandRoute;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

@RegisterCommand
public class ListConfigCommand extends Command {

    public ListConfigCommand() {
        super("listconfig");
    }

    @Override
    public CommandRoute[] getRoutes() {
        return new CommandRoute[] {
                new CommandRoute(null)
        };
    }

    @Override
    public void execute(String route, Object[] args) {
        try {
            var configs = CONFIG_SERVICE.getConfigSerializer().listConfigs();

            if (configs.isEmpty()) {
                CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}No configs found."));
                return;
            }

            StringBuilder builder = new StringBuilder("Configs: ");
            for (int i = 0; i < configs.size(); i++) {
                builder.append("{global}").append(configs.get(i)).append("{gray}");
                if (i < configs.size() - 1) builder.append(", ");
            }

            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format(builder.toString()));

        } catch (Exception e) {
            CHAT_SERVICE.sendPersistent(this.getName(), CAT_FORMAT.format("{gray}Failed to list configs: {global}" + e + "{gray}."));
        }
    }
}
