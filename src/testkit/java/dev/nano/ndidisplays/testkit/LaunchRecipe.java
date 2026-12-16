package dev.nano.ndidisplays.testkit;

import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Takes the place of the game in {@code runTestServer -PlaunchRecipe}: writes down how it was started. */
public final class LaunchRecipe {

    private LaunchRecipe() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, Object> recipe = new LinkedHashMap<>();
        recipe.put("jvm", ManagementFactory.getRuntimeMXBean().getInputArguments());
        recipe.put("classpath", System.getProperty("java.class.path"));
        recipe.put("args", List.of(args));
        Map<String, String> env = new LinkedHashMap<>();
        System.getenv().forEach((key, value) -> {
            if (key.equals("MOD_CLASSES") || key.equals("MCP_MAPPINGS")) {
                env.put(key, value);
            }
        });
        recipe.put("env", env);
        Files.writeString(Path.of(System.getProperty("testkit.recipe")),
                new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(recipe));
    }
}
