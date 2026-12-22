package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Taming, first ability: a sword hit on a target Witherblade keeps bleeding sends your nearby pets at it;
 * from level 2 their bites refresh the bleed.
 */
public final class BloodScent extends PairAbility<BloodScent.Config> {
  private static final Id WITHER = Id.minecraft("wither");

  private final Map<UUID, Hunt> hunts = new ConcurrentHashMap<>();

  public BloodScent(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
    requires(SwordsBloodyBlade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof LivingRef pet && e.entity() instanceof LivingRef bitten) {
      Hunt hunt = hunts.get(pet.uuid());
      if (hunt != null && hunt.target().equals(bitten.uuid()) && hunt.until() >= System.currentTimeMillis()
          && getActiveLevel(hunt.player()) >= getConfig().refreshFromLevel && SwordsKit.bleeding(bitten)) {
        fire(hunt.player(), bitten, bitten.location(), false, hunt);
        return;
      }
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || SwordsKit.bleedLevel(combat.attacker()) <= 0
        || !SwordsKit.bleeding(combat.target())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    hunts.values().removeIf((Hunt hunt) -> hunt.player().uuid().equals(id));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    Hunt bite = context(Hunt.class);
    return bite == null ? send(use.player(), target, use.level()) : refresh(use.player(), target);
  }

  private Outcome send(PlayerRef player, LivingRef target, int level) {
    long now = System.currentTimeMillis();
    hunts.values().removeIf((Hunt hunt) -> hunt.until() < now);
    int sent = 0;
    int limit = byLevel(getConfig().petsByLevel, level);
    for (LivingRef pet : SwordsKit.pets(player, target.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (sent >= limit) {
        break;
      }
      if (!(pet instanceof MobRef mob) || pet.uuid().equals(target.uuid())) {
        continue;
      }
      sent++;
      hunts.put(pet.uuid(), new Hunt(player, target.uuid(), now + getConfig().huntMillis));
      LivingRef current = mob.target();
      if (current == null || !current.uuid().equals(target.uuid())) {
        mob.setTarget(target);
        cue(pet.location().add(0, 1, 0), new FxCue(SwordsPairCues.BLOOD_SCENT, FxArgs.builder().vector("to", target.location().add(0, 1, 0).position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.ANGRY_VILLAGER, 1, 0.2D, 0.2D, 0.2D, 0D, 0D));
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private Outcome refresh(PlayerRef player, LivingRef target) {
    Witherblade witherblade = witherblade();
    int witherbladeLevel = witherblade == null ? 0 : witherblade.getActiveLevel(player);
    if (witherbladeLevel <= 0) {
      return Outcome.MISSED;
    }
    long millis = witherblade.getDurationMillis(witherbladeLevel);
    int ticks = (int) Math.max(1L, millis / 50L);
    EffectInstance wither = target.effect(WITHER);
    if (wither != null && wither.durationTicks() >= ticks) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(WITHER, ticks, wither == null ? 0 : wither.amplifier()));
    witherblade.stopHealing(target, millis);
    if (!FidelityKit.outline("adapt:swords/blood_scent", player, target, Rgb.of(0xB01818), ticks)) {
      fx(target.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.DAMAGE_INDICATOR, 3, 0.2D, 0.2D, 0.2D, 0.05D, 0D);
    }
    return Outcome.lasting(target, ticks);
  }

  private static @Nullable Witherblade witherblade() {
    Witherblade witherblade = PairAbility.owned(Witherblade.ID, Witherblade.class);
    return witherblade != null && witherblade.isEnabled() ? witherblade : null;
  }

  private record Hunt(PlayerRef player, UUID target, long until) {
  }

  @ConfigDescription("A sword hit on a bleeding target sends your nearby pets at it; their bites can refresh the bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most pets sent at the bleeding target at levels 1, 2 and 3.", impact = "Higher values turn more of your pets on one target.")
    int[] petsByLevel = {2, 4, 16};
    @ConfigDoc(value = "Blocks around the bleeding target in which your pets answer, at levels 1, 2 and 3.", impact = "Higher values reach pets farther away.")
    double[] radiusByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Lowest level at which a sent pet's bite refreshes the bleed.", impact = "Lower values give bite refreshes sooner; above 3 turns them off.")
    int refreshFromLevel = 2;
    @ConfigDoc(value = "How long a sent pet's bites count toward the refresh, in milliseconds.", impact = "Higher values let a chase run longer before a new sword hit is needed.")
    long huntMillis = 10_000L;
  }
}
