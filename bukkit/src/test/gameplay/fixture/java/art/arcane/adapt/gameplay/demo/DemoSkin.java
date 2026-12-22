package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.Fixtures;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Signed skins for an offline stage. An online stage exports the authenticated textures property of a filmed account;
 * the recorder copies one file per account into {@link #STAGE_FOLDER} before the stage boots, and the fixture puts each
 * on the profile it names at pre-login so every client, that player's own included, draws that skin.
 */
public final class DemoSkin implements Listener {
    /** The folder of {@code <player>.json} skins the recorder copies into the data folder of an offline stage. */
    public static final String STAGE_FOLDER = "studio-skins";
    private static final String TEXTURES = "textures";
    private static final String EXPORTS = "skins";
    private static final String FILE_NAME = "[A-Za-z0-9_-]{1,64}";

    private final JavaPlugin plugin;
    private final Map<String, ProfileProperty> textures;

    private DemoSkin(JavaPlugin plugin, Map<String, ProfileProperty> textures) {
        this.plugin = plugin;
        this.textures = textures;
    }

    /** Applies every staged skin to the studio player it names; a stage without the folder is left alone. */
    public static void install(JavaPlugin plugin) {
        Path folder = plugin.getDataFolder().toPath().resolve(STAGE_FOLDER);
        if (!Files.isDirectory(folder)) {
            return;
        }
        Map<String, ProfileProperty> textures = new HashMap<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path path : files.filter((Path file) -> file.getFileName().toString().endsWith(".json")).sorted().toList()) {
                JsonObject document = read(path);
                String name = text(document, "name");
                if (!Fixtures.isStudioPlayer(name) || !path.getFileName().toString().equals(name + ".json")) {
                    throw new IllegalStateException("Staged skin " + path.getFileName() + " must be <name>.json for a studio player, found " + name);
                }
                textures.put(name, texture(document));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        plugin.getServer().getPluginManager().registerEvents(new DemoSkin(plugin, Map.copyOf(textures)), plugin);
        plugin.getLogger().info("Staged the signed skins of " + String.join(", ", textures.keySet().stream().sorted().toList()));
    }

    /** Writes the player's signed textures property to {@code skins/<file name>.json} and replies with its path. */
    public static String export(JavaPlugin plugin, Player player, String fileName) {
        if (!fileName.matches(FILE_NAME)) {
            throw new IllegalArgumentException("Skin file name must be 1-64 letters, digits, dashes or underscores");
        }
        ProfileProperty property = player.getPlayerProfile().getProperties().stream()
                .filter((ProfileProperty candidate) -> TEXTURES.equals(candidate.getName()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(player.getName() + " has no textures property; export it from an online stage"));
        if (!property.isSigned() || property.getValue().isBlank()) {
            throw new IllegalStateException(player.getName() + " has an unsigned textures property; export it from an online stage");
        }
        JsonObject entry = new JsonObject();
        entry.addProperty("name", TEXTURES);
        entry.addProperty("value", property.getValue());
        entry.addProperty("signature", property.getSignature());
        JsonArray properties = new JsonArray();
        properties.add(entry);
        JsonObject document = new JsonObject();
        document.addProperty("name", player.getName());
        document.addProperty("id", player.getUniqueId().toString());
        document.add("properties", properties);
        Path folder = plugin.getDataFolder().toPath().resolve(EXPORTS);
        Path target = folder.resolve(fileName + ".json");
        Path partial = folder.resolve(fileName + ".json.part");
        try {
            Files.createDirectories(folder);
            Files.writeString(partial, document.toString(), StandardCharsets.UTF_8);
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return "ADAPT_QA DEMO SKIN " + target.toAbsolutePath();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        String name = event.getName();
        ProfileProperty texture = textures.get(name);
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || texture == null) {
            return;
        }
        PlayerProfile profile = event.getPlayerProfile();
        profile.removeProperty(TEXTURES);
        profile.setProperty(texture);
        event.setPlayerProfile(profile);
        plugin.getLogger().info("Applied the staged skin to " + name);
    }

    private static JsonObject read(Path path) {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Unable to read the staged skin " + path, failure);
        }
    }

    private static ProfileProperty texture(JsonObject document) {
        JsonArray properties = document.getAsJsonArray("properties");
        if (properties == null) {
            throw new IllegalStateException("The staged skin has no properties");
        }
        for (JsonElement element : properties) {
            JsonObject property = element.getAsJsonObject();
            if (TEXTURES.equals(text(property, "name"))) {
                return new ProfileProperty(TEXTURES, text(property, "value"), text(property, "signature"));
            }
        }
        throw new IllegalStateException("The staged skin has no textures property");
    }

    private static String text(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
            throw new IllegalStateException("The staged skin requires " + name);
        }
        return value.getAsString();
    }
}
