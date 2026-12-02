package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import art.arcane.adapt.mod.registry.entity.AdaptField;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/** Area effects with enter and leave tracking, tick scaling, sight and projectile blocking, and dry space. */
public final class ModFieldPort implements FieldPort {
    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");
    private static final double SIGHT_RANGE = 24.0D;
    private static final int DISPLACE_TICKS = 5;
    private static final Set<AdaptField> DRIVEN = ConcurrentHashMap.newKeySet();

    private final List<ModField> fields = new CopyOnWriteArrayList<>();

    public ModFieldPort() {
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            for (ModField field : fields) {
                field.close();
            }
            fields.clear();
        });
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Optional<Field> open(Loc center, FieldSpec spec) {
        Objects.requireNonNull(spec, "spec");
        ServerLevel level = center == null ? null : ModRefs.world(center.world());
        if (level == null || spec.radius() <= 0.0D) {
            return Optional.empty();
        }
        ModField field = new ModField(level, new Vec3(center.x(), center.y(), center.z()), null, spec);
        fields.add(field);
        return Optional.of(field);
    }

    @Override
    public Optional<Field> attach(EntityRef entity, FieldSpec spec) {
        Objects.requireNonNull(spec, "spec");
        Entity host = entity == null ? null : ModRefs.entity(entity);
        if (host == null || host.isRemoved() || !(host.level() instanceof ServerLevel level) || spec.radius() <= 0.0D) {
            return Optional.empty();
        }
        ModField field = new ModField(level, host.position(), host, spec);
        fields.add(field);
        return Optional.of(field);
    }

    /** Whether an open field drives this entity; one that no field drives removes itself. */
    public static boolean drives(AdaptField entity) {
        return DRIVEN.contains(entity);
    }

    private void tick(MinecraftServer server) {
        if (fields.isEmpty()) {
            return;
        }
        for (ModField field : fields) {
            field.tick();
            if (!field.active) {
                fields.remove(field);
            }
        }
    }

    private static final class ModField implements Field {
        private final ServerLevel level;
        private final Entity host;
        private final FieldSpec spec;
        private final UUID owner;
        private final Map<Entity, EntityRef> inside = new HashMap<>();
        private Vec3 center;
        private volatile double radius;
        private volatile FxArgs args;
        private volatile boolean active = true;
        private volatile boolean dirty = true;
        private AdaptField visual;
        private FluidDisplacement displaced;
        private int age;

        private ModField(ServerLevel level, Vec3 center, Entity host, FieldSpec spec) {
            this.level = level;
            this.center = center;
            this.host = host;
            this.spec = spec;
            this.radius = spec.radius();
            this.args = spec.args();
            this.owner = spec.owner() == null ? null : spec.owner().uuid();
        }

        @Override
        public Loc center() {
            return ModRefs.loc(level, center, 0.0F, 0.0F);
        }

        @Override
        public double radius() {
            return radius;
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public Collection<EntityRef> inside() {
            return List.copyOf(inside.values());
        }

        @Override
        public void resize(double value) {
            if (value > 0.0D) {
                radius = value;
                dirty = true;
            }
        }

        @Override
        public void update(FxArgs value) {
            args = Objects.requireNonNull(value, "value");
            dirty = true;
        }

        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            for (Map.Entry<Entity, EntityRef> entry : new ArrayList<>(inside.entrySet())) {
                leave(entry.getKey(), entry.getValue());
            }
            inside.clear();
            if (visual != null) {
                DRIVEN.remove(visual);
                visual.discard();
                visual = null;
            }
            if (displaced != null) {
                displaced.restore();
                displaced = null;
            }
        }

        private double height() {
            return spec.height() > 0.0D ? spec.height() : radius;
        }

        /** What clients draw: an attached field also names its host, so its look follows the host smoothly. */
        private FieldState state() {
            FxArgs shown = host == null ? args : FxArgs.builder(args).integer(FieldState.HOST, host.getId()).build();
            return new FieldState(spec.shape(), radius, height(), shown);
        }

        private void show() {
            if (visual != null && visual.isRemoved()) {
                DRIVEN.remove(visual);
                visual = null;
            }
            if (visual == null) {
                if (!level.isLoaded(BlockPos.containing(center.x, center.y, center.z))) {
                    return;
                }
                AdaptField created = new AdaptField(AdaptEntityTypes.FIELD, level);
                created.style(spec.style());
                created.setPos(center.x, center.y, center.z);
                created.state(state());
                DRIVEN.add(created);
                if (!level.addFreshEntity(created)) {
                    DRIVEN.remove(created);
                    return;
                }
                visual = created;
                dirty = false;
                return;
            }
            if (host != null) {
                visual.setPos(center.x, center.y, center.z);
            }
            if (dirty) {
                dirty = false;
                visual.state(state());
            }
        }

        private void tick() {
            if (!active) {
                return;
            }
            age++;
            if ((spec.lifetimeTicks() > 0 && age > spec.lifetimeTicks()) || (host != null && host.isRemoved())) {
                close();
                return;
            }
            if (host != null) {
                center = host.position();
            }
            show();
            double height = height();
            if (spec.displacesFluid() && (age == 1 || age % DISPLACE_TICKS == 0)) {
                if (displaced == null) {
                    displaced = new FluidDisplacement(level);
                }
                displaced.clear(center, spec.shape(), radius, height);
            }
            double[] bounds = FieldGeometry.bounds(spec.shape(), radius, height);
            AABB box = new AABB(center.x - bounds[0], center.y - bounds[1], center.z - bounds[0],
                center.x + bounds[0], center.y + bounds[2], center.z + bounds[0]);
            Map<Entity, Boolean> now = new HashMap<>();
            for (Entity entity : level.getEntities((Entity) null, box, (Entity candidate) -> candidate != host
                && !(candidate instanceof AdaptField))) {
                Vec3 at = entity.position();
                if (FieldGeometry.contains(spec.shape(), radius, height, at.x - center.x, at.y - center.y,
                    at.z - center.z)) {
                    now.put(entity, Boolean.TRUE);
                }
            }
            for (Map.Entry<Entity, EntityRef> entry : new ArrayList<>(inside.entrySet())) {
                if (!now.containsKey(entry.getKey()) || entry.getKey().isRemoved()) {
                    inside.remove(entry.getKey());
                    leave(entry.getKey(), entry.getValue());
                }
            }
            for (Entity entity : now.keySet()) {
                if (!inside.containsKey(entity)) {
                    EntityRef ref = ModRefs.entity(entity);
                    inside.put(entity, ref);
                    enter(entity, ref);
                }
            }
            for (Map.Entry<Entity, EntityRef> entry : new ArrayList<>(inside.entrySet())) {
                if (spec.stopsProjectiles() && entry.getKey() instanceof Projectile projectile && !owned(projectile)) {
                    projectile.setDeltaMovement(Vec3.ZERO);
                }
                call(spec.onTick(), entry.getValue());
            }
            if (spec.blocksSight()) {
                blockSight(box.inflate(SIGHT_RANGE));
            }
        }

        private void enter(Entity entity, EntityRef ref) {
            if (spec.tickScale() != 1.0D && !(entity instanceof Player)) {
                int left = spec.lifetimeTicks() > 0 ? Math.max(1, spec.lifetimeTicks() - age) : 0;
                TimePort.current().scale(ref, spec.tickScale(), left);
            }
            call(spec.onEnter(), ref);
        }

        private void leave(Entity entity, EntityRef ref) {
            if (spec.tickScale() != 1.0D && !(entity instanceof Player) && !entity.isRemoved()) {
                TimePort.current().clear(ref);
            }
            call(spec.onLeave(), ref);
        }

        private boolean owned(Projectile projectile) {
            Entity shooter = projectile.getOwner();
            return owner != null && shooter != null && owner.equals(shooter.getUUID());
        }

        private void blockSight(AABB around) {
            for (Entity entity : level.getEntities((Entity) null, around, (Entity candidate) -> candidate instanceof Mob)) {
                Mob mob = (Mob) entity;
                LivingEntity target = mob.getTarget();
                if (target != null && inside.containsKey(mob) != inside.containsKey(target)) {
                    mob.setTarget(null);
                }
            }
        }

        private void call(BiConsumer<Field, EntityRef> hook, EntityRef ref) {
            if (hook == null) {
                return;
            }
            try {
                hook.accept(this, ref);
            } catch (RuntimeException failure) {
                LOGGER.error("Field hook failed for {}", spec.style(), failure);
            }
        }
    }
}
