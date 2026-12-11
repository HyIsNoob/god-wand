package net.godwand.skill;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GodWandAdvancementsTest {

    @Test
    void allAdvancementsHaveValidParentsAndTranslations() throws Exception {
        Path root = Path.of("..").toAbsolutePath().normalize();
        Path advDir = root.resolve("common/src/main/resources/data/godwand/advancement");
        Path langDir = root.resolve("common/src/main/resources/assets/godwand/lang");
        JsonObject en = JsonParser.parseString(Files.readString(langDir.resolve("en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(langDir.resolve("zh_cn.json"))).getAsJsonObject();

        Map<String, JsonObject> parsed = new HashMap<>();
        try (var stream = Files.list(advDir)) {
            for (Path p : stream.filter(Files::isRegularFile).toList()) {
                String name = p.getFileName().toString();
                assertTrue(name.endsWith(".json"), "Unexpected file in advancement dir: " + name);
                String id = name.substring(0, name.length() - 5);
                JsonObject obj = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                parsed.put(id, obj);
            }
        }

        for (String expected : List.of("use_10", "use_11", "ice_lance", "ice_aura", "ice_slash", "ice_shatter")) {
            assertTrue(parsed.containsKey(expected), "Missing advancement: " + expected);
        }

        for (var entry : parsed.entrySet()) {
            String id = entry.getKey();
            JsonObject obj = entry.getValue();
            if (!id.equals("root")) {
                assertTrue(obj.has("parent"), "Missing parent on " + id);
                String parent = obj.get("parent").getAsString();
                assertTrue(parent.startsWith("godwand:"), "Unexpected parent namespace on " + id + ": " + parent);
                String parentId = parent.substring("godwand:".length());
                assertTrue(parsed.containsKey(parentId), "Missing parent " + parent + " for " + id);
            }
            JsonObject display = obj.getAsJsonObject("display");
            assertNotNull(display, "Missing display on " + id);
            String titleKey = display.getAsJsonObject("title").get("translate").getAsString();
            String descKey = display.getAsJsonObject("description").get("translate").getAsString();
            assertTrue(en.has(titleKey) && !en.get(titleKey).getAsString().isBlank(), "Missing en_us key: " + titleKey);
            assertTrue(en.has(descKey) && !en.get(descKey).getAsString().isBlank(), "Missing en_us key: " + descKey);
            assertTrue(zh.has(titleKey) && !zh.get(titleKey).getAsString().isBlank(), "Missing zh_cn key: " + titleKey);
            assertTrue(zh.has(descKey) && !zh.get(descKey).getAsString().isBlank(), "Missing zh_cn key: " + descKey);
        }
    }
}
