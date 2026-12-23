package art.arcane.adapt.mod.platform.entity;

import art.arcane.adapt.mod.platform.ModGoalsFactory;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.data.AdaptMobAwareness;
import art.arcane.adapt.mod.platform.data.AdaptSunBurn;
import art.arcane.adapt.mod.platform.mixin.CopperGolemAccess;
import art.arcane.adapt.mod.platform.mixin.CreeperAccess;
import art.arcane.adapt.mod.platform.mixin.MobAccess;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.level.block.WeatheringCopper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ModMobRef extends ModLivingRef implements MobRef {
    private static final Map<UUID, TaskHandle> HELD = new ConcurrentHashMap<>();
    private static final long WAXED_TICK = -2L;

    public ModMobRef(Mob mob) {
        super(mob);
    }

    public Mob mob() {
        return (Mob) handle();
    }

    @Override
    public LivingRef target() {
        LivingEntity target = mob().getTarget();
        return target == null ? null : ModRefs.living(target);
    }

    /**
     * Brain-driven mobs (axolotls, piglins, hoglins, wardens, frogs and the rest) attack whatever their attack target
     * memory holds and ignore the target field, so for them the memory is written and the field follows it. The brain
     * mixin posts the one target event for that write.
     */
    @Override
    public void setTarget(LivingRef target) {
        Mob mob = mob();
        LivingEntity living = target == null ? null : ModRefs.living(target);
        Brain<?> brain = mob.getBrain();
        if (!brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            mob.setTarget(living);
            return;
        }
        if (living == null) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        } else {
            brain.setMemory(MemoryModuleType.ATTACK_TARGET, living);
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        }
        ((MobAccess) mob).adapt$setTargetField(brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null));
    }

    @Override
    public boolean isAware() {
        return ((AdaptMobAwareness) mob()).adapt$isAware();
    }

    @Override
    public void setAware(boolean aware) {
        ((AdaptMobAwareness) mob()).adapt$setAware(aware);
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
        return mob().getNavigation().moveTo(destination.x(), destination.y(), destination.z(), speed);
    }

    @Override
    public boolean hasPath() {
        return !mob().getNavigation().isDone();
    }

    @Override
    public void stopPathing() {
        mob().getNavigation().stop();
    }

    @Override
    public void lookAt(Loc target) {
        mob().getLookControl().setLookAt(target.x(), target.y(), target.z());
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
        LivingEntity living = target == null ? null : ModRefs.living(target);
        if (living == null || !(mob() instanceof RangedAttackMob ranged)) {
            return false;
        }
        ranged.performRangedAttack(living, 1F);
        return true;
    }

    @Override
    public boolean isPlayerCreated() {
        return mob() instanceof IronGolem golem && golem.isPlayerCreated();
    }

    @Override
    public void setPlayerCreated(boolean created) {
        if (mob() instanceof IronGolem golem) {
            golem.setPlayerCreated(created);
        }
    }

    @Override
    public int weatheringStage() {
        return mob() instanceof CopperGolem golem ? golem.getWeatherState().ordinal() : 0;
    }

    @Override
    public boolean isWaxed() {
        return mob() instanceof CopperGolem golem && ((CopperGolemAccess) golem).adapt$nextWeatheringTick() == WAXED_TICK;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
        if (!(mob() instanceof CopperGolem golem)) {
            return;
        }
        WeatheringCopper.WeatherState[] states = WeatheringCopper.WeatherState.values();
        golem.setWeatherState(states[Math.max(0, Math.min(states.length - 1, stage))]);
        if (waxed) {
            ((CopperGolemAccess) golem).adapt$setNextWeatheringTick(WAXED_TICK);
        }
    }

    @Override
    public CopperGolemState copperGolemState() {
        return mob() instanceof CopperGolem golem ? CopperGolemState.valueOf(golem.getState().name()) : CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
        if (mob() instanceof CopperGolem golem && state != null) {
            golem.setState(net.minecraft.world.entity.animal.golem.CopperGolemState.valueOf(state.name()));
        }
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
        ((AdaptSunBurn) mob()).adapt$setBurnsInDaylight(burns);
    }

    @Override
    public MobGoalsRef goals() {
        ModGoalsFactory factory = ModHosts.goals();
        if (factory == null) {
            throw new IllegalStateException("No mob goal factory registered");
        }
        return factory.goals(mob());
    }
    @Override
    public boolean commandAttack(LivingRef target, int ticks) {
        LivingEntity living = target == null ? null : ModRefs.living(target);
        Mob mob = mob();
        if (living == null || !living.isAlive() || !mob.isAlive()) {
            return false;
        }
        setTarget(target);
        Brain<?> brain = mob.getBrain();
        if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
            brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, living.getUUID(), Math.max(1, ticks));
        }
        UUID id = mob.getUUID();
        TaskHandle previous = HELD.remove(id);
        if (previous != null) {
            previous.cancel();
        }
        AdaptScheduler scheduler = ModPlatform.scheduler();
        if (scheduler == null || ticks <= 1) {
            return true;
        }
        int[] left = {ticks};
        TaskHandle[] handle = new TaskHandle[1];
        handle[0] = scheduler.repeatEntity(this, () -> {
            if (--left[0] <= 0 || !living.isAlive() || living.isRemoved()) {
                handle[0].cancel();
                HELD.remove(id, handle[0]);
                return;
            }
            if (mob().getTarget() != living) {
                setTarget(target);
            }
        }, 1L, 1L, () -> HELD.remove(id));
        HELD.put(id, handle[0]);
        return true;
    }

    /** Brain mobs wait out their attack cooldown memory; a creeper's swell goes back as far. Goal mobs are unreachable. */
    @Override
    public boolean delayAttack(int ticks) {
        if (ticks <= 0) {
            return false;
        }
        Mob mob = mob();
        if (mob instanceof CreeperAccess creeper) {
            creeper.adapt$setSwell(Math.max(0, creeper.adapt$swell() - ticks));
            return true;
        }
        Brain<?> brain = mob.getBrain();
        if (!brain.checkMemory(MemoryModuleType.ATTACK_COOLING_DOWN, MemoryStatus.REGISTERED)) {
            return false;
        }
        long left = brain.hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN)
            ? Math.max(0L, brain.getTimeUntilExpiry(MemoryModuleType.ATTACK_COOLING_DOWN)) : 0L;
        brain.setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, Boolean.TRUE, left + ticks);
        return true;
    }

    /** Only the warden's sonic boom keeps its timer in memory; the other special attacks live inside their goals. */
    @Override
    public boolean delaySpecial(int ticks) {
        Brain<?> brain = mob().getBrain();
        if (ticks <= 0 || !brain.checkMemory(MemoryModuleType.SONIC_BOOM_COOLDOWN, MemoryStatus.REGISTERED)) {
            return false;
        }
        long left = brain.hasMemoryValue(MemoryModuleType.SONIC_BOOM_COOLDOWN)
            ? Math.max(0L, brain.getTimeUntilExpiry(MemoryModuleType.SONIC_BOOM_COOLDOWN)) : 0L;
        brain.setMemoryWithExpiry(MemoryModuleType.SONIC_BOOM_COOLDOWN, Unit.INSTANCE, left + ticks);
        return true;
    }

    @Override
    public int fuse() {
        return mob() instanceof CreeperAccess creeper ? creeper.adapt$swell() : 0;
    }

    @Override
    public boolean resetFuse() {
        if (mob() instanceof CreeperAccess creeper) {
            creeper.adapt$setSwell(0);
            return true;
        }
        return false;
    }

    @Override
    public boolean setMaxFuse(int ticks) {
        if (mob() instanceof CreeperAccess creeper) {
            creeper.adapt$setMaxSwell(Math.max(1, ticks));
            return true;
        }
        return false;
    }
}
