package qouteall.dimlib.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import qouteall.dimlib.DimLibConstants;
import qouteall.dimlib.platform.DimLibPlatform;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class DimLibConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String KEY_SUPPRESS = "suppressExperimentalWarning";

    public static boolean suppressExperimentalWarning = false;

    private static Path configPath() {
        return DimLibPlatform.get().getConfigDir().resolve(DimLibConstants.MODID + ".json");
    }

    public static void load() {
        Path path = configPath();
        if (!Files.exists(path)) {
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonObject obj = GSON.fromJson(reader, JsonObject.class);
            if (obj != null && obj.has(KEY_SUPPRESS) && obj.get(KEY_SUPPRESS).isJsonPrimitive()) {
                suppressExperimentalWarning = obj.get(KEY_SUPPRESS).getAsBoolean();
            }
        }
        catch (Exception e) {
            DimLibConstants.LOGGER.warn("Failed to read DimLib config at {}, using defaults", path, e);
        }
    }

    public static void save() {
        Path path = configPath();
        try {
            Files.createDirectories(path.getParent());
            JsonObject obj = new JsonObject();
            obj.addProperty(KEY_SUPPRESS, suppressExperimentalWarning);
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(obj, writer);
            }
        }
        catch (IOException e) {
            DimLibConstants.LOGGER.warn("Failed to write DimLib config at {}", path, e);
        }
    }
}
