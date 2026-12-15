package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** On-demand evidence from the recording client, scoped to one take on the client thread. */
public final class TakeEvidence {
    private static JsonArray entries;
    private static final Set<Integer> lit = new HashSet<>();
    private static ChatVisiblity original;

    private TakeEvidence() {
    }

    static void start() {
        if (System.getProperty("adapt.ui.mailbox") == null || active()) {
            throw new IllegalStateException("Expected an idle recording client");
        }
        entries = new JsonArray();
    }

    public static boolean active() {
        return entries != null;
    }

    static void visibility(Minecraft client, String name) {
        if (!active()) {
            throw new IllegalStateException("Chat visibility changes require an active take");
        }
        if (original == null) {
            original = client.options.chatVisibility().get();
        }
        client.options.chatVisibility().set(ChatVisiblity.valueOf(name.toUpperCase(Locale.ROOT)));
        client.options.broadcastOptions();
    }

    static JsonObject stop(Minecraft client) {
        JsonObject response = UiBridge.ok();
        response.add("observations", entries);
        entries = null;
        lit.clear();
        if (original != null) {
            client.options.chatVisibility().set(original);
            original = null;
            client.options.broadcastOptions();
        }
        return response;
    }

    static void sample(Minecraft client) {
        if (!active() || client.level == null || client.player == null) {
            return;
        }
        int count = 0;
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity == client.player || entity.distanceToSqr(client.player) > 64 * 64) {
                continue;
            }
            if (entity instanceof Player player && !player.isInvisible()) {
                if (player.isBlocking()) {
                    add("body", "shield", player.getId());
                }
                if (player.isUsingItem() && player.getUseItem().is(Items.BOW) && player.getTicksUsingItem() >= 5) {
                    add("body", "bow", player.getId());
                }
                if (player.walkAnimation.speed() > 0.10F) {
                    add("body", "walk", player.getId());
                }
                if (SwingState.active(player)) {
                    add("body", "swing", player.getId());
                }
            }
            if (entity.isCurrentlyGlowing()) {
                count++;
                if (lit.add(entity.getId())) {
                    add("glow", entity instanceof Mob ? "mob" : "other", entity.getId());
                }
            } else {
                lit.remove(entity.getId());
            }
        }
        if (count > 0) {
            add("lit", "count", count);
        }
    }

    public static void add(String type, String name, Number value) {
        if (active()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("tick", UiBridge.ticks());
            entry.addProperty("type", type);
            entry.addProperty("name", name);
            entry.addProperty("value", value);
            entries.add(entry);
        }
    }
}
