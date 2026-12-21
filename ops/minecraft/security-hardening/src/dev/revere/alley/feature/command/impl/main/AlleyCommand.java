package dev.revere.alley.feature.command.impl.main;

import dev.revere.alley.library.command.BaseCommand;
import dev.revere.alley.library.command.CommandArgs;
import dev.revere.alley.library.command.annotation.CommandData;
import dev.revere.alley.library.command.annotation.CompleterData;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class AlleyCommand extends BaseCommand {
    @CompleterData(name = "apexduels")
    public List<String> complete(CommandArgs args) {
        return args.getArgs().length == 1 && args.getSender().hasPermission(getAdminPermission())
                ? Arrays.asList("reload", "debug", "core", "items") : Collections.emptyList();
    }

    @CommandData(name = "apexduels", inGameOnly = false, usage = "/apexduels",
            description = "Информация о дуэлях APEX.")
    @Override public void onCommand(CommandArgs args) {
        args.getSender().sendMessage("§f§lAPEX §d§lDUELS");
        args.getSender().sendMessage("§7Дуэли и тренировки §8· §dmc-apex.ru");
        if (args.getSender().hasPermission(getAdminPermission())) {
            args.getSender().sendMessage("§7Управление: §f/apexduels reload §8| §fdebug §8| §fcore §8| §fitems");
        }
    }
}
