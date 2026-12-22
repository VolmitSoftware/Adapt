package art.arcane.adapt.client.world;

import art.arcane.adapt.client.projectile.ProjectileClient;
import art.arcane.adapt.client.projectile.TrailBuffer;
import art.arcane.adapt.mod.registry.entity.AdaptBolt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Line segments that follow live entities: the trails behind bolts, and the streak a homing bolt or a steered arrow
 * carrying the seek trail is drawn as. ENTITY marks are glow outlines, never boxes.
 */
final class EntityLines {
    private static final int TRAIL_COLOR = 0xFFFFFF;
    private static final Set<Integer> TRAILED = new HashSet<>();

    private EntityLines() {
    }

    /** Adds this frame's entity lines; {@code camera} is where the frame is seen from. */
    static void add(List<double[]> lines, float partialTick, art.arcane.adapt.platform.value.Vec3 camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            trails(lines, level, partialTick, camera);
        }
    }

    private static void trails(List<double[]> lines, ClientLevel level, float partialTick,
                               art.arcane.adapt.platform.value.Vec3 camera) {
        Set<Integer> seen = new HashSet<>();
        Set<Integer> seeking = SeekTrails.advance(level.getGameTime());
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved()) {
                continue;
            }
            if (!seeking.isEmpty() && seeking.contains(entity.getId())) {
                seen.add(entity.getId());
                net.minecraft.world.phys.Vec3 last = entity.getPosition(0.0F);
                net.minecraft.world.phys.Vec3 head = entity.getPosition(partialTick);
                SeekTrails.draw(lines, entity.getId(), new art.arcane.adapt.platform.value.Vec3(last.x, last.y, last.z),
                        new art.arcane.adapt.platform.value.Vec3(head.x, head.y, head.z), camera);
                continue;
            }
            if (!(entity instanceof AdaptBolt)) {
                continue;
            }
            seen.add(entity.getId());
            if (entity instanceof AdaptBolt bolt && bolt.link() >= 0) {
                BoltStreak.add(lines, bolt.flownAt(partialTick), bolt.flownPath(), BoltStyle.DEFAULT);
                continue;
            }
            net.minecraft.world.phys.Vec3 at = entity.getPosition(partialTick);
            TrailBuffer trail = ProjectileClient.trail(entity.getId(),
                    new art.arcane.adapt.platform.value.Vec3(at.x, at.y, at.z));
            List<art.arcane.adapt.platform.value.Vec3> points = trail.points();
            for (int index = 0; index + 1 < points.size(); index++) {
                art.arcane.adapt.platform.value.Vec3 from = points.get(index);
                art.arcane.adapt.platform.value.Vec3 to = points.get(index + 1);
                int alpha = Math.round(trail.taper(index) * 200.0F);
                lines.add(new double[]{from.x(), from.y(), from.z(), to.x(), to.y(), to.z(),
                        (alpha << 24) | TRAIL_COLOR});
            }
        }
        for (Integer gone : TRAILED) {
            if (!seen.contains(gone)) {
                ProjectileClient.forget(gone);
            }
        }
        TRAILED.clear();
        TRAILED.addAll(seen);
    }
}
