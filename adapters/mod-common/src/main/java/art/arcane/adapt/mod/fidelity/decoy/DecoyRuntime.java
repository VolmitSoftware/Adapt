package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.mod.event.CombatHooks;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.entity.AdaptDecoy;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Every live decoy, ticked on the server thread: life, wandering, luring the mobs its spec names and the hits they land. */
public final class DecoyRuntime {
    public static final DecoyRuntime INSTANCE = new DecoyRuntime();
    static final int LURE_INTERVAL = 10;
    static final int WANDER_INTERVAL = 40;
    static final double WALK_SPEED = 0.12D;
    static final double PATH_SPEED = 1.0D;
    private static final Id ATTACK_DAMAGE = Id.minecraft("attack_damage");

    private final Map<AdaptDecoy, ModDecoy> live = new IdentityHashMap<>();
    private final AtomicBoolean hooked = new AtomicBoolean();
    private final Random random = new Random();

    private DecoyRuntime() {
    }

    void start() {
        if (hooked.compareAndSet(false, true)) {
            ModHosts.onServerTick(server -> tick());
            ModHosts.onServerStopping(server -> clear());
        }
    }

    /** Whether a live decoy drives this entity; one that none drives removes itself. */
    public boolean drives(AdaptDecoy entity) {
        return live.containsKey(entity);
    }

    /** A hit on the decoy entity; the owner's own hits pass through. */
    public boolean struck(AdaptDecoy entity, Entity attacker, float amount) {
        ModDecoy decoy = live.get(entity);
        if (decoy == null || !decoy.active()) {
            return false;
        }
        EntityRef source = attacker == null ? null : ModRefs.entity(attacker);
        if (source != null && source.uuid().equals(decoy.owner().uuid())) {
            return false;
        }
        decoy.hit(source, amount);
        return true;
    }

    Optional<Decoy> spawn(PlayerRef owner, Loc at, DecoySpec spec) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptDecoy entity = new AdaptDecoy(AdaptEntityTypes.DECOY, level);
        entity.style(spec.style());
        entity.owner(owner.uuid(), spec.mimicEquipment());
        if (spec.mimicEquipment()) {
            ServerPlayer source = ModRefs.player(owner);
            if (source != null) {
                entity.copyEquipment(source);
            }
        }
        entity.setPos(at.x(), at.y(), at.z());
        entity.setYRot(spec.wallNormal() == null ? at.yaw() : DecoyMath.facingWall(spec.wallNormal()));
        entity.look(spec.pose().ordinal(), spec.tint() == null ? -1 : spec.tint().packed());
        ModDecoy decoy = new ModDecoy(this, entity, owner, spec, new Vec3(at.x(), at.y(), at.z()));
        live.put(entity, decoy);
        if (!level.addFreshEntity(entity)) {
            live.remove(entity);
            return Optional.empty();
        }
        decoy.bind(ModRefs.entity(entity));
        return Optional.of(decoy);
    }

    Optional<Decoy> of(Entity entity) {
        return entity instanceof AdaptDecoy decoy ? Optional.ofNullable(live.get(decoy)) : Optional.empty();
    }

    List<Decoy> owned(UUID owner) {
        List<Decoy> owned = new ArrayList<>();
        for (ModDecoy decoy : live.values()) {
            if (decoy.active() && decoy.owner().uuid().equals(owner)) {
                owned.add(decoy);
            }
        }
        return owned;
    }

    void end(ModDecoy decoy) {
        if (!decoy.close()) {
            return;
        }
        live.remove(decoy.handle());
        decoy.handle().discard();
        if (decoy.spec().onEnd() != null) {
            decoy.spec().onEnd().accept(decoy);
        }
    }

    private void tick() {
        if (live.isEmpty()) {
            return;
        }
        for (ModDecoy decoy : new ArrayList<>(live.values())) {
            tick(decoy);
        }
    }

    private void tick(ModDecoy decoy) {
        int age = decoy.age();
        PlayerRef owner = decoy.owner();
        if (decoy.handle().isRemoved() || !owner.isOnline() || decoy.expired()) {
            end(decoy);
            return;
        }
        DecoySpec spec = decoy.spec();
        if (spec.wander() > 0.0D && age % WANDER_INTERVAL == 0 && !decoy.handle().walking()) {
            Vec3 home = decoy.home();
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double reach = random.nextDouble() * spec.wander();
            decoy.handle().walkTo(new Vec3(home.x + (Math.cos(angle) * reach), home.y,
                home.z + (Math.sin(angle) * reach)), WALK_SPEED);
        }
        if (spec.lureRadius() > 0.0D) {
            lure(decoy, age % LURE_INTERVAL == 0);
        }
    }

    private void lure(ModDecoy decoy, boolean refresh) {
        EntityRef self = decoy.entity();
        if (refresh) {
            double radius = decoy.spec().lureRadius();
            List<MobRef> lured = new ArrayList<>();
            for (EntityRef near : self.nearbyEntities(radius, Math.max(3.0D, radius / 2.0D), radius)) {
                if (near instanceof MobRef mob && lures(mob, decoy.spec())) {
                    lured.add(mob);
                }
            }
            decoy.lured(lured);
        }
        Loc at = self.location();
        for (MobRef mob : decoy.lured()) {
            if (!mob.isValid() || mob.isDead()) {
                continue;
            }
            LivingRef target = mob.target();
            if (target != null && !target.uuid().equals(decoy.owner().uuid())) {
                continue;
            }
            if (target != null) {
                mob.setTarget(null);
            }
            double reach = DecoyMath.meleeReach(mob.width(), self.width());
            if (mob.location().distanceSquared(at) > reach * reach) {
                if (refresh) {
                    mob.pathTo(at, PATH_SPEED);
                }
                continue;
            }
            mob.lookAt(at);
            if (decoy.mayStrike(mob.uuid())) {
                mob.swingHand(Hand.MAIN_HAND);
                double damage = mob.attributeValue(ATTACK_DAMAGE);
                // The lure goal uses a non-living target. Send the swing through the same hooks as a direct hit
                // so shield stacks, counters and cancellation also work on a modded server.
                if (decoy.handle().level() instanceof ServerLevel level) {
                    float amount = CombatHooks.damagingObject(decoy.handle(), level,
                        level.damageSources().mobAttack(ModRefs.living(mob)), Double.isFinite(damage) ? (float) damage : 1.0F);
                    if (amount >= 0.0F) {
                        decoy.hit(mob, amount);
                    }
                }
                if (!decoy.active()) {
                    return;
                }
            }
        }
    }

    /** Whether the decoy {@code spec} describes lures {@code mob}, a live mob within its radius. */
    static boolean lures(MobRef mob, DecoySpec spec) {
        return !mob.isDead() && mob.isValid() && spec.lures().test(mob);
    }

    private void clear() {
        for (ModDecoy decoy : new ArrayList<>(live.values())) {
            decoy.close();
            decoy.handle().discard();
        }
        live.clear();
    }
}
