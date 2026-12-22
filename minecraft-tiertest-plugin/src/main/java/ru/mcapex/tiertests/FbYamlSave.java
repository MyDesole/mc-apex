package ru.mcapex.tiertests;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class FbYamlSave {
    private FbYamlSave() {}

    static YamlConfiguration snapshot(YamlConfiguration source) {
        YamlConfiguration copy = new YamlConfiguration();
        copySection(source, copy);
        return copy;
    }

    private static void copySection(ConfigurationSection source, ConfigurationSection target) {
        for (Map.Entry<String, Object> entry : source.getValues(false).entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof ConfigurationSection) {
                copySection((ConfigurationSection) value, target.createSection(key));
            } else {
                target.set(key, copyValue(value));
            }
        }
    }

    private static Object copyValue(Object value) {
        if (value instanceof List<?>) {
            List<Object> copy = new ArrayList<>();
            for (Object element : (List<?>) value) copy.add(copyValue(element));
            return copy;
        }
        if (value instanceof Map<?, ?>) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                copy.put(entry.getKey(), copyValue(entry.getValue()));
            }
            return copy;
        }
        return value;
    }

    static void write(YamlConfiguration snapshot, File file) throws IOException {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        snapshot.save(temp);
        try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
