package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Blocking leading Pickaxe, third ability: for a moment after each swing at natural rock, the off-hand shield stops
 * hits from any side as if it were raised in their path. These stops run no block reactions.
 */
public final class WorkingGuard extends PairAbility<WorkingGuard.Config> {
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private final Map<UUID, Long> openUntil = playerState();
  private final Map<UUID, Long> lastStop = playerState();

  public WorkingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.pc(byLevel(c.shareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(c.intervalMillisByLevel, level), 2), 2);
    statLore(v, Format.duration(c.windowMillis, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void swung(BlockDamageEvent e) {
    open(e.player(), e.block());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void mined(BlockBreakEvent e) {
    open(e.player(), e.block());
  }

  private void open(PlayerRef p, BlockRef block) {
    if (getActiveLevel(p) > 0 && RubbleGuard.minedRock(p, block)) {
      openUntil.put(p.uuid(), AdaptApi.clock().millis() + getConfig().windowMillis);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || p.isBlocking() || !GUARDED.contains(e.cause())
        || e.damage() <= 0D || getActiveLevel(p) <= 0) {
      return;
    }
    Long until = openUntil.get(p.uuid());
    long now = AdaptApi.clock().millis();
    ItemRef shield = p.inventory().offHand();
    if (until == null || now > until || !BlockingShields.isShield(shield) || p.hasCooldown(BlockingShields.SHIELD)
        || p.hasCooldown(shield.type())) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (attacker != null && e.damager() == attacker && ItemKinds.isAxe(attacker.equipment(EquipmentSlot.MAIN_HAND))) {
      openUntil.remove(p.uuid());
      p.setCooldown(BlockingShields.SHIELD, getConfig().axeDisableTicks);
      return;
    }
    Long last = lastStop.get(p.uuid());
    if (last != null && now - last < byLevel(getConfig().intervalMillisByLevel, getActiveLevel(p))) {
      return;
    }
    fire(p, attacker, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef p = use.player();
    if (hit == null || hit.isCancelled()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    RubbleGuard rubble = RubbleGuard.of(getSlot());
    boolean paidInRubble = rubble != null && rubble.getActiveLevel(p) > 0 && rubble.spend(p, 1) > 0;
    if (!paidInRubble) {
      ItemRef shield = p.inventory().offHand();
      if (!shield.isUnbreakable() && shield.maxDamage() - shield.damage() <= c.durabilityPerHit) {
        return Outcome.MISSED;
      }
      BlockingShields.wear(this, p, c.durabilityPerHit);
    }
    long now = AdaptApi.clock().millis();
    long interval = byLevel(c.intervalMillisByLevel, use.level());
    lastStop.put(p.uuid(), now);
    hit.setDamage(hit.damage() * (1D - byLevel(c.shareByLevel, use.level())));
    AdaptApi.scheduler().runEntity(p, () -> {
      Vec3 push = p.velocity();
      p.setVelocity(new Vec3(push.x() * c.knockbackShare, push.y(), push.z() * c.knockbackShare));
    }, 1);
    HudStatus.cooldown(p, this, interval);
    addStat(p, "blocking.working-guard.stops", 1);
    p.swingHand(Hand.OFF_HAND);
    Vec3 toward = hit.damager().location().position().subtract(p.location().position()).withY(0D);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_WORKING_GUARD,
        FxArgs.builder().vector("direction", toward.lengthSquared() < 1.0E-6D ? toward : toward.normalize())
            .flag("rubble", paidInRubble).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 5, 0, 1.0D, 0.25D, 0.25D, 0.1D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  @ConfigDescription("After each swing at natural rock with a pickaxe, the off-hand shield blocks hits from any side for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the guard holds after each swing or break, in milliseconds.", impact = "Higher values keep the guard up between slower swings.")
    long windowMillis = 1_500L;
    @ConfigDoc(value = "Share of a stopped hit's damage the shield takes at levels 1, 2 and 3.", impact = "Higher values stop more of each hit.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Least time between two stopped hits at levels 1, 2 and 3, in milliseconds.", impact = "Lower values stop hits more often.")
    long[] intervalMillisByLevel = {1_500L, 1_000L, 750L};
    @ConfigDoc(value = "Shield durability each stopped hit costs when no rubble pays it.", impact = "Higher values wear the shield faster.")
    int durabilityPerHit = 2;
    @ConfigDoc(value = "Share of the knockback a stopped hit still gives.", impact = "Higher values push the miner further.")
    double knockbackShare = 0.5D;
    @ConfigDoc(value = "Ticks an axe hit disables the shield for, as vanilla does.", impact = "Higher values keep the shield down longer after an axe.")
    int axeDisableTicks = 100;
  }
}
