package dev.revere.alley.feature.command.impl.main.impl;

import dev.revere.alley.core.config.ConfigService;
import dev.revere.alley.library.command.BaseCommand;
import dev.revere.alley.library.command.CommandArgs;
import dev.revere.alley.library.command.annotation.CommandData;

public final class AlleyReloadCommand extends BaseCommand {
    @CommandData(name = "apexduels.reload", isAdminOnly = true, inGameOnly = false,
            usage = "/apexduels reload", description = "Перечитать настройки дуэлей APEX.")
    @Override public void onCommand(CommandArgs args) {
        plugin.getService(ConfigService.class).reloadConfigs();
        args.getSender().sendMessage("§f§lAPEX §d§lDUELS §8· §fНастройки обновлены.");
    }
}
