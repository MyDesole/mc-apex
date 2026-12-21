package ru.mcapex.tiertests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

final class BwReplaySkins {
    private BwReplaySkins() {}

    /** The signed skins applied by ApexSkins live in its cache instead of the online GameProfile. */
    static void fillMissing(BwReplayFile replay, Path cache, boolean preferServerSkin) throws IOException {
        if (!Files.isRegularFile(cache)) return;
        try (Reader reader=Files.newBufferedReader(cache, StandardCharsets.UTF_8)) {
            JsonObject data=new JsonParser().parse(reader).getAsJsonObject();
            for (BwReplayFile.Actor actor:replay.actors) {
                if (!preferServerSkin && actor.textures.stream().anyMatch(Property::hasSignature)) continue;
                JsonElement element=data.get(actor.id.toString());
                if (element==null || !element.isJsonObject()) continue;
                JsonObject skin=element.getAsJsonObject();
                String value=string(skin,"value"), signature=string(skin,"signature");
                if (value.isEmpty() || signature.isEmpty() || value.length()>16000 || signature.length()>4000) continue;
                actor.textures.clear();
                actor.textures.add(new Property("textures",value,signature));
            }
        } catch (IllegalStateException | com.google.gson.JsonParseException invalid) {
            throw new IOException("Could not read the ApexSkins cache",invalid);
        }
    }

    private static String string(JsonObject object,String key) {
        JsonElement element=object.get(key);
        return element!=null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() ? element.getAsString() : "";
    }
}
