package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Hunter, third ability: the axe hit that brings hunted game to a full Sunder shred locks its special
 * attack for a few seconds, slows it, and doubles the Apex Predator ramp the shredder builds on it. The lock cancels
 * launched projectiles (ghast fireballs, breeze wind charges), evoker spells, the launching knockback of tossing mobs
 * and the ravager's ram and roar push, and the warden's sonic boom damage; where the platform supports it, the mob's
 * special timer is pushed back too. Bosses take only the slowness; players, pets and player-built golems nothing.
 */
public final class BroughtLow extends PairAbility<BroughtLow.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Set<Id> SLOW_ONLY = Set.of(Id.minecraft("wither"), Id.minecraft("ender_dragon"),
      Id.minecraft("elder_guardian"));
  private static final Rgb DULL_RED = new Rgb(120, 30, 30);
  private final Map<UUID, Lock> locks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> rested = new ConcurrentHashMap<>();

  public BroughtLow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(SunderingCleave.ID);
    AxesKit.onShred(this, this::shredded);
    ApexPredator.rampScale(Id.adapt("axes/pair/brought_low"), (PlayerRef player, LivingRef target) ->
        lockedBy(target, player) ? getConfig().apexStepScale : 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lockSecondsByLevel, level) * 1000L, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().perMobCooldownMillisByLevel, level), 0), 2);
  }

  private void shredded(PlayerRef attacker, LivingRef target, int before, int after, int cap, double armorRemoved) {
    if (cap > 0 && before < cap && after >= cap && getActiveLevel(attacker) > 0 && eligible(target)) {
      fire(attacker, target, target.location(), false, new Shred(target));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Shred shred = context(Shred.class);
    if (shred == null) {
      return Outcome.MISSED;
    }
    LivingRef target = shred.target();
    PlayerRef player = use.player();
    int level = use.level();
    long now = AdaptApi.clock().millis();
    long cooldown = byLevel(getConfig().perMobCooldownMillisByLevel, level);
    Long last = rested.get(target.uuid());
    if (last != null && now - last < cooldown) {
      return Outcome.MISSED;
    }
    rested.values().removeIf((Long at) -> now - at >= cooldown);
    rested.put(target.uuid(), now);
    int ticks = Math.max(1, byLevel(getConfig().lockSecondsByLevel, level) * 20);
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, byLevel(getConfig().slownessByLevel, level)));
    boolean slowOnly = slowOnly(target);
    if (!slowOnly) {
      locks.put(target.uuid(), new Lock(player.uuid(), now + ticks * 50L));
      if (target instanceof MobRef mob) {
        mob.delaySpecial(ticks);
      }
    }
    addStat(player, "axes.brought-low.locks", 1);
    show(player, target, slowOnly);
    return Outcome.QUIET;
  }

  /** Whether {@code entity}'s special attack is locked right now. */
  public boolean locked(EntityRef entity) {
    Lock lock = locks.get(entity.uuid());
    if (lock == null) {
      return false;
    }
    if (lock.until() > AdaptApi.clock().millis()) {
      return true;
    }
    locks.remove(entity.uuid(), lock);
    return false;
  }

  private boolean lockedBy(LivingRef target, PlayerRef player) {
    Lock lock = locks.get(target.uuid());
    return lock != null && lock.owner().equals(player.uuid()) && locked(target);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef projectile = e.projectile();
    EntityRef shooter = projectile.shooter();
    if (shooter != null && locked(shooter)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntitySpellCastEvent e) {
    if (locked(e.caster())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    EntityRef attacker = e.attacker();
    if (attacker != null && locked(attacker)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() == DamageCause.SONIC_BOOM && locked(e.damager())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    locks.remove(e.entity().uuid());
    rested.remove(e.entity().uuid());
  }

  @Override
  public void unregister() {
    locks.clear();
    rested.clear();
    super.unregister();
  }

  /** Hunted game that is not a player, a pet, a player-built golem or another claimed creature. */
  private static boolean eligible(LivingRef target) {
    return !(target instanceof PlayerRef) && HunterBigGameHunter.isHuntedGame(target) && !TargetRules.claimed(target)
        && !(target instanceof MobRef mob && mob.isPlayerCreated());
  }

  private static boolean slowOnly(LivingRef target) {
    return target.has(EntityTrait.BOSS) || SLOW_ONLY.contains(target.type());
  }

  /** Cracked plate shards drop in a ring from the beast and a dull red outline shows on it once. */
  private void show(PlayerRef player, LivingRef target, boolean slowOnly) {
    AxesKit.mark(this, player, target, DULL_RED, false, getConfig().outlineTicks);
    cue(target, new FxCue(AxesDeclarations.CUE_BROUGHT_LOW, FxArgs.builder().number("height", target.height())
            .number("width", target.width()).flag("slow", slowOnly).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .ring(Particles.dust(SkillMaterial.AXES_STEEL, 0.7F), Math.max(0.6D, target.width()), 12, target.height() * 0.6D)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), 6, 0D, target.height() * 0.5D, 0D, 0.3D, 0D)
            .chord(Sounds.BLOCK_ANVIL_LAND, 0.5F, 0.5F, Sounds.ITEM_SHIELD_BREAK, 0.6F, 0.8F));
  }

  private record Shred(LivingRef target) {
  }

  private record Lock(UUID owner, long until) {
  }

  @ConfigDescription("Fully shredding big game stops its special attack for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds the special attack stays locked at levels 1, 2 and 3.", impact = "Higher values keep the beast disarmed longer.")
    int[] lockSecondsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Slowness amplifier at levels 1, 2 and 3; 0 is Slowness I.", impact = "Higher values slow the beast more.")
    int[] slownessByLevel = {0, 1, 1};
    @ConfigDoc(value = "Milliseconds before the same creature can be locked again at levels 1, 2 and 3.", impact = "Lower values lock the same beast more often.")
    long[] perMobCooldownMillisByLevel = {12_000L, 10_000L, 8_000L};
    @ConfigDoc(value = "How many times faster Apex Predator's ramp builds on a locked creature.", impact = "Higher values ramp faster during the lock.")
    int apexStepScale = 2;
    @ConfigDoc(value = "Ticks the dull red outline shows on a locked creature.", impact = "Higher values keep the outline longer.")
    int outlineTicks = 10;
  }
}
