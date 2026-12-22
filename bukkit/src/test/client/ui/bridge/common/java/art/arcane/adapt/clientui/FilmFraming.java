package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * What a filming camera keeps in frame, read every rendered frame: the midpoint of the actor and the subject; the spot
 * at sword reach in front of the actor while a melee subject is still walking in; a projectile in flight instead of
 * both while it is the focus. With no subject, or a subject not loaded, it frames the actor.
 */
final class FilmFraming {
    private UUID actor;
    private UUID subject;
    private Vec3 point;
    private double[] melee;
    private double meleeBlocks;
    private UUID focus;
    private long focusUntil;

    /** Replaces the anchors from a film request: {@code actor}, then {@code subject} (uuid) or {@code point}, and {@code melee}. */
    void anchors(JsonObject input) {
        actor = UUID.fromString(Json.string(input, "actor", ""));
        subject = input.has("subject") ? UUID.fromString(Json.string(input, "subject", "")) : null;
        point = input.has("point") ? vector(input.getAsJsonArray("point")) : null;
        if (input.has("melee")) {
            JsonArray offset = input.getAsJsonArray("melee");
            melee = new double[]{offset.get(0).getAsDouble(), offset.get(1).getAsDouble()};
            meleeBlocks = Json.number(input, "meleeBlocks");
        } else {
            melee = null;
        }
        focus = null;
    }

    /** Frames the entity {@code id} alone until the bridge tick {@code until}. */
    void focus(UUID id, long until) {
        focus = id;
        focusUntil = until;
    }

    /** The point to frame {@code partial} of a tick after the last tick, or null when even the actor is not loaded. */
    Vec3 framed(Minecraft client, float partial) {
        if (focus != null && UiBridge.ticks() < focusUntil) {
            Entity flying = Gameplay.entity(client, focus);
            if (flying != null) {
                return flying.getPosition(partial);
            }
        }
        focus = null;
        Entity body = actor == null ? null : Gameplay.entity(client, actor);
        if (body == null) {
            return null;
        }
        Vec3 centre = Gameplay.centre(body, partial);
        Vec3 other = point;
        if (subject != null) {
            Entity found = Gameplay.entity(client, subject);
            other = found == null ? null : Gameplay.centre(found, partial);
        }
        if (other == null) {
            return centre;
        }
        double across = Math.hypot(other.x - centre.x, other.z - centre.z);
        if (melee != null && across > meleeBlocks) {
            return new Vec3(centre.x + melee[0], centre.y, centre.z + melee[1]);
        }
        return centre.add(other).scale(0.5D);
    }

    private static Vec3 vector(JsonArray values) {
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }
}
