package me.unknownskittle.saturnic.api.model.command;

import static me.unknownskittle.saturnic.api.SaturnicApi.CAT_FORMAT;
import static me.unknownskittle.saturnic.api.SaturnicApi.CHAT_SERVICE;

public class CommandSource {

    public void info(String msg) {
        CHAT_SERVICE.sendPersistent("Command", CAT_FORMAT.format("{gray}"+msg));
    }

    public void error(String msg) {
        CHAT_SERVICE.sendPersistent("Command", CAT_FORMAT.format("{red}" + msg));
    }
}