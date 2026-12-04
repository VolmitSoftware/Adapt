package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Discovery leading Stealth, second ability: your Field Notes bonus against a species counts for more on hits the
 * creature never saw coming.
 */
public final class BlindsideNotes extends PairAbility<BlindsideNotes.Config> {
  public BlindsideNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(multiplier(level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof MobRef victim)) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    if (attacker == null || getActiveLevel(attacker) <= 0 || !unaware(victim, attacker)) {
      return;
    }
    fire(attacker, victim, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    PlayerProfile data = getPlayer(use.player());
    if (e == null || victim == null || data == null || !PairFinds.notesActive(use.player())) {
      return Outcome.MISSED;
    }
    double extra = SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) * (multiplier(use.level()) - 1D);
    if (extra <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + extra);
    cue(victim, FxCue.of(DiscoveryDeclarations.CUE_INK_SLASH), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  /** Whether the creature was not after the attacker and could not see them. */
  static boolean unaware(MobRef victim, PlayerRef attacker) {
    LivingRef target = victim.target();
    return (target == null || !target.uuid().equals(attacker.uuid())) && !victim.hasLineOfSight(attacker);
  }

  double multiplier(int level) {
    return Math.max(1D, byLevel(getConfig().multiplierByLevel, level));
  }

  @ConfigDescription("Your Field Notes bonus counts for more on hits the creature never saw coming.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Field Notes bonus multiplier on unseen hits at levels 1, 2 and 3.", impact = "Higher values make ambushes hit harder.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
  }
}
