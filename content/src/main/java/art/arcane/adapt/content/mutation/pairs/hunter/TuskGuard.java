package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Blocking, second ability: while you hold Apex Predator, which stands in for Big Game Hunter, blocking
 * a ravager, warden, iron golem or other big game takes no knockback and wears the shield less.
 */
public final class TuskGuard extends PairAbility<TuskGuard.Config> {
  private final Map<UUID, Guard> guards = playerState();

  public TuskGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().wearCutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && player.isBlocking() && getActiveLevel(player) > 0
        && HunterBigGameHunter.isLargeQuarry(e.damager()) && HunterKit.apex(player) != null) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    guards.put(use.player().uuid(), new Guard(System.currentTimeMillis() + getConfig().windowMillis,
        byLevel(getConfig().wearCutByLevel, use.level())));
    cue(use.player().eyeLocation(), new FxCue(HunterPairCues.TUSK_GUARD, FxArgs.builder().vector("direction", use.player().eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityKnockbackEvent e) {
    if (e.entity() instanceof PlayerRef player && guard(player) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerItemDamageEvent e) {
    Guard guard = BlockingShields.isShield(e.item()) ? guard(e.player()) : null;
    if (guard != null && e.damage() > 0) {
      e.setDamage((int) Math.floor((e.damage() * (1D - guard.cut())) + 1.0E-9D));
    }
  }

  private Guard guard(PlayerRef player) {
    Guard guard = guards.get(player.uuid());
    if (guard == null || guard.until() < System.currentTimeMillis()) {
      return null;
    }
    return guard;
  }

  private record Guard(long until, double cut) {
  }

  @ConfigDescription("Blocking big game takes no knockback and wears your shield less while you hold Apex Predator.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shield wear taken away at levels 1, 2 and 3.", impact = "Higher values keep your shield whole longer.")
    double[] wearCutByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "How long after the blocked hit knockback and wear are cut, in milliseconds.", impact = "Higher values cover later knockback and wear from the same hit.")
    long windowMillis = 250L;
  }
}
