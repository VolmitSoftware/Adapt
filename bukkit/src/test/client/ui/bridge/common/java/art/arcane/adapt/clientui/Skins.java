package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

/** Skin reporting exists on 26.x only; older targets report no loaded skin and no tab-list rows. */
final class Skins {
    private Skins() {
    }

    static void describe(Minecraft client, JsonObject player) {
        player.addProperty("skinLoaded", false);
        player.add("skinUrl", null);
    }

    static JsonArray players(Minecraft client) {
        return new JsonArray();
    }
}
