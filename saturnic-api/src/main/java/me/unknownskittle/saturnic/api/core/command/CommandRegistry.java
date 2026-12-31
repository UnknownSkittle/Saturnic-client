package me.unknownskittle.saturnic.api.core.command;

import me.unknownskittle.saturnic.api.annotation.RegisterCommand;
import me.unknownskittle.saturnic.api.model.command.Command;
import me.unknownskittle.saturnic.api.util.ClasspathScanner;

import java.util.Set;
import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public class CommandRegistry {

    public static void registerAnnotatedCommands(CommandStorage storage) {
        Set<Class<? extends Command>> classes = ClasspathScanner.findAnnotated(Command.class, RegisterCommand.class);

        for (Class<? extends Command> clazz : classes) {
            try {
                Command command = clazz.getDeclaredConstructor().newInstance();
                storage.addCommand(command);
            } catch (Exception e) {
                LOGGER.error("Failed to instantiate command: " + clazz.getName(), e);
            }
        }
    }
}