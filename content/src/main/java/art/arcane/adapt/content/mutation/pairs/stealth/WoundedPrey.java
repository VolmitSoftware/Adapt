package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Hunter, third ability: a hit that leaves a mob below a share of its health makes it panic. It drops
 * every target and runs from you, and it counts as unseen for your next hit, so Death Mark can finish it. Once per
 * mob; bosses and wardens never panic.
 */
public final class WoundedPrey extends PairAbility<WoundedPrey.Config> {
  private final Set<UUID> panicked = ConcurrentHashMap.newKeySet();

  public WoundedPrey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().thresholdByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().panicMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    PlayerRef player;
    LivingRef target;
    int level;
    Adaptation.AttackContext melee = resolveAttackContext(e);
    if (melee != null && melee.target() instanceof LivingRef living) {
      player = melee.attacker();
      target = living;
      level = melee.level();
    } else {
      Adaptation.ProjectileContext shot = resolveProjectileContext(e);
      if (shot == null) {
        return;
      }
      player = shot.attacker();
      target = shot.target();
      level = shot.level();
    }
    if (!(target instanceof MobRef mob) || target instanceof PlayerRef || mob.isDead() || TargetRules.isBoss(mob)
        || TargetRules.claimed(mob) || panicked.contains(mob.uuid())) {
      return;
    }
    double left = mob.health() - e.finalDamage();
    if (left <= 0D || left > mob.maxHealth() * byLevel(getConfig().thresholdByLevel, level)) {
      return;
    }
    fire(player, mob, mob.location(), Mutations.farmed(player, mob), mob);
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef mob = context(MobRef.class);
    PlayerRef player = use.player();
    if (mob == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    if (panicked.size() >= c.maxRemembered) {
      panicked.clear();
    }
    panicked.add(mob.uuid());
    int ticks = (int) Math.max(1L, c.panicMillis / 50L);
    LoseTarget.drop(mob);
    StealthUnseen.mark(mob, player, ticks);
    MobGoals.avoid(mob, player, c.fleeRadius, ticks);
    DeathMark deathMark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
    if (deathMark != null && deathMark.getActiveLevel(player) > 0) {
      deathMark.open(player, mob, c.panicMillis);
    }
    StalkersTrail stalkers = HunterKit.stalkers(player);
    HunterBloodTrail trail = StealthKit.enabled(HunterBloodTrail.ID, HunterBloodTrail.class);
    if (stalkers != null) {
      stalkers.refresh(player, mob);
    } else if (trail != null) {
      trail.start(player, mob);
    }
    addStat(player, "stealth.wounded-prey.panics", 1);
    cue((EntityRef) mob, new FxCue(StealthDeclarations.cue("wounded_prey"), FxArgs.builder().number("ticks", ticks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 8, 0.35D, 1.0F)
            .sound(Sounds.ENTITY_WOLF_WHINE, 0.8F, 1.6F));
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    panicked.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    panicked.remove(e.entity().uuid());
  }

  @Override
  public void unregister() {
    panicked.clear();
    super.unregister();
  }

  @ConfigDescription("A mob you wound below a share of its health panics, flees and counts as unseen for your next hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of its maximum health a hit must leave a mob at or below to make it panic, at levels 1, 2 and 3.", impact = "Higher values panic mobs sooner in the fight.")
    double[] thresholdByLevel = {0.4D, 0.5D, 0.6D};
    @ConfigDoc(value = "How long the mob panics and counts as unseen for you, in milliseconds.", impact = "Higher values give a longer window to finish it.")
    long panicMillis = 3000L;
    @ConfigDoc(value = "How far from you a panicking mob runs, in blocks.", impact = "Higher values send it farther away.")
    double fleeRadius = 12D;
    @ConfigDoc(value = "Mobs remembered as already panicked before the record is cleared.", impact = "Bounds memory.")
    int maxRemembered = 4096;
  }
}
