package ru.mcapex.pvpaudit;

import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.event.events.FlagEvent;

/** Typed native channel: no deprecated Bukkit bridge and no eager verbose formatting. */
final class GrimTrace {
    private final PvpAudit plugin;
    GrimTrace(PvpAudit plugin){this.plugin=plugin;}
    void start(){
        GrimAPIProvider.get().getEventBus().get(FlagEvent.class).onFlagSupplier(GrimAPIProvider.get().getGrimPlugin(plugin),(user,check,verbose,cancelled) -> {
            plugin.grim(user.getUniqueId(),check.getCheckName(),check.getViolations(),cancelled);
            return cancelled;
        },1000,false);
    }
    void stop(){GrimAPIProvider.get().getEventBus().unregisterAllListeners(GrimAPIProvider.get().getGrimPlugin(plugin));}
}
