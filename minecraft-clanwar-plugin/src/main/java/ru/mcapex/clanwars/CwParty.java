package ru.mcapex.clanwars;

import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;

/** Adapts the installed ApexParty store, including parties whose leader is offline. */
final class CwParty {
    private CwParty() {}

    static void disband(Plugin party, UUID member) throws ReflectiveOperationException {
        Object store = field(party, "store");
        Object group = method(store, "group", UUID.class).invoke(store, member);
        if (group == null) return;

        UUID owner = (UUID) field(group, "owner");
        Method remove = method(store, "remove", UUID.class);
        Method sync = method(party, "sync");
        Method broadcast = method(party, "broadcast", Collection.class, String.class);
        Object members = remove.invoke(store, owner);
        sync.invoke(party);
        broadcast.invoke(party, members, "§7Группа распущена перед клановой войной.");
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static Method method(Object target, String name, Class<?>... types) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method;
    }
}
