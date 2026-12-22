package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Measures the view on the client drawing it. One sample per recorded tick keeps the
 * critical part of a shot free of synchronous camera queries.
 */
final class FramingTrail {
    private final JsonArray samples = new JsonArray();
    private final UUID actor;
    private final UUID target;
    private final double radius;
    private Vec3 centre;
    private double halfHeight = 0.5D;
    private long sampled = -1L;

    FramingTrail(JsonObject spec) {
        actor = spec.has("actor") ? UUID.fromString(spec.get("actor").getAsString()) : null;
        radius = spec.has("radius") ? Json.number(spec, "radius") : 0.0D;
        if (!Double.isFinite(radius) || radius < 0.0D || radius > 16.0D) {
            throw new IllegalArgumentException("Invalid framing radius");
        }
        if (spec.has("subject") == spec.has("point")) {
            throw new IllegalArgumentException("Expected one subject or point");
        }
        if (spec.has("subject")) {
            target = UUID.fromString(spec.get("subject").getAsString());
        } else {
            target = null;
            JsonArray point = spec.getAsJsonArray("point");
            centre = new Vec3(point.get(0).getAsDouble(), point.get(1).getAsDouble(), point.get(2).getAsDouble());
        }
    }

    JsonArray samples() {
        return samples;
    }

    void frame(Minecraft client, float partial) {
        long tick = UiBridge.ticks();
        if (sampled == tick) {
            return;
        }
        sampled = tick;
        LocalPlayer player = client.player;
        Entity body = actor == null ? player : Gameplay.entity(client, actor);
        Entity focus = target == null ? null : target.equals(actor) ? body : Gameplay.entity(client, target);
        if (focus != null) {
            centre = Gameplay.centre(focus, partial);
            halfHeight = 0.5D * focus.getBbHeight();
        }
        JsonObject frame = new JsonObject();
        if (body != null && centre != null && (focus != null || target == null || !target.equals(actor))) {
            // For a defeated mob the last observed impact location remains the point of interest.
            JsonArray points = new JsonArray();
            points.add(point(centre));
            points.add(point(centre.add(0.0D, -halfHeight, 0.0D)));
            points.add(point(centre.add(0.0D, halfHeight, 0.0D)));
            Vec3 feet = body.getPosition(partial);
            if (actor != null) {
                points.add(point(feet));
                points.add(point(feet.add(0.0D, body.getBbHeight(), 0.0D)));
            }
            if (target != null && !target.equals(actor)) {
                frame.addProperty("spacing", Math.hypot(centre.x - feet.x, centre.z - feet.z));
                frame.addProperty("lastSeen", focus == null);
            }
            if (radius > 0.0D) {
                double y = Math.toRadians(player.getYRot());
                double p = Math.toRadians(player.getXRot());
                axis(points, new Vec3(-Math.cos(y), 0.0D, -Math.sin(y)));
                axis(points, new Vec3(-Math.sin(y) * Math.sin(p), Math.cos(p), Math.cos(y) * Math.sin(p)));
            }
            JsonArray projected = Gameplay.project(client, points, player.getEyePosition(partial));
            frame.add("subject", projected.get(0));
            frame.add("span", section(projected, 1, 2));
            if (actor != null) {
                frame.add("actor", section(projected, 3, 2));
            }
            if (radius > 0.0D) {
                frame.add("fit", section(projected, projected.size() - 4, 4));
            }
        }
        JsonArray row = new JsonArray();
        row.add(tick);
        row.add(frame);
        samples.add(row);
    }

    private void axis(JsonArray points, Vec3 vector) {
        points.add(point(centre.add(vector.scale(-radius))));
        points.add(point(centre.add(vector.scale(radius))));
    }

    private static JsonArray point(Vec3 p) {
        JsonArray row = new JsonArray();
        row.add(p.x);
        row.add(p.y);
        row.add(p.z);
        return row;
    }

    private static JsonArray section(JsonArray rows, int index, int count) {
        JsonArray result = new JsonArray();
        for (int i = 0; i < count; i++) {
            result.add(rows.get(index + i));
        }
        return result;
    }
}
