package me.unknownskittle.saturnic.api.core.config;

import me.unknownskittle.saturnic.api.model.setting.ColorSetting;
import me.unknownskittle.saturnic.api.model.setting.KeyBindSetting;
import me.unknownskittle.saturnic.api.model.setting.Setting;

import static me.unknownskittle.saturnic.api.SaturnicApi.*;

public enum ConfigMode {
    SETTINGS {
        @Override
        public boolean accept(Setting<?> setting) {
            return !(setting instanceof KeyBindSetting)
                    && !(setting instanceof ColorSetting);
        }
    },
    KEYBIND {
        @Override
        public boolean accept(Setting<?> setting) {
            return setting instanceof KeyBindSetting;
        }
    },
    COLOR {
        @Override
        public boolean accept(Setting<?> setting) {
            return setting instanceof ColorSetting;
        }
    },
    ALL {
        @Override
        public boolean accept(Setting<?> setting) {
            return true;
        }
    };

    public abstract boolean accept(Setting<?> setting);
}
