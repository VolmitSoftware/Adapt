package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;

/**
 * The skins the client draws, read from the server's player list: a skin counts as loaded once its body texture is the
 * downloaded one rather than a default.
 */
final class Skins {
    private Skins() {
    }

    static void describe(Minecraft client, JsonObject player) {
        ClientPacketListener connection = client.getConnection();
        PlayerInfo own = client.player == null || connection == null ? null : connection.getPlayerInfo(client.player.getUUID());
        String url = own == null ? null : url(own);
        player.addProperty("skinLoaded", url != null);
        player.addProperty("skinUrl", url);
    }

    static JsonArray players(Minecraft client) {
        JsonArray rows = new JsonArray();
        ClientPacketListener connection = client.getConnection();
        if (connection == null) {
            return rows;
        }
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            JsonObject row = new JsonObject();
            row.addProperty("name", info.getProfile().name());
            row.addProperty("skinUrl", url(info));
            rows.add(row);
        }
        return rows;
    }

    private static String url(PlayerInfo info) {
        return info.getSkin().body() instanceof ClientAsset.DownloadedTexture downloaded ? downloaded.url() : null;
    }
}
