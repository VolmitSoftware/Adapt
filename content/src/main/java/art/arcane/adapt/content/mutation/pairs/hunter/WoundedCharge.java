package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Kinetics, first ability: the speed burst Blood Frenzy grants after a hit counts as a charge, so your
 * next spear hit soon after deals part of Lancer's full charge damage.
 */
public final class WoundedCharge extends PairAbility<WoundedCharge.Config> {
  private final Map<UUID, Long> armed = playerState();

  public WoundedCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    requires(BloodFrenzy.ID, Lancer.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().windowMillis, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().chargeShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && HunterKit.reacts(player, BloodFrenzy.ID)) {
      armed.put(player.uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    Adaptation.MeleeContext combat = lancer == null ? null : resolveMeleeContext(e, lancer::isLance);
    if (combat == null) {
      return;
    }
    Long until = armed.get(combat.attacker().uuid());
    if (until != null && until >= System.currentTimeMillis() && HunterKit.level(combat.attacker(), Lancer.ID) > 0) {
      fire(combat.attacker(), combat.target(), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    if (e == null || lancer == null || armed.remove(use.player().uuid()) == null) {
      return Outcome.MISSED;
    }
    double bonus = lancer.getBonusCap(lancer.getActiveLevel(use.player())) * byLevel(getConfig().chargeShareByLevel, use.level());
    e.setDamage(e.damage() * (1D + bonus));
    if (use.target() != null) {
      cue(use.target().location().add(0D, use.target().height() * 0.5D, 0D), new FxCue(HunterPairCues.WOUNDED_CHARGE, FxArgs.builder().vector("direction", use.target().location().position().subtract(use.player().location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter
          .burst(Particles.CRIT, 6, 0.3D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blood Frenzy's speed burst after a hit counts as a charge for your next spear hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the hit the charge waits for a spear hit, in milliseconds.", impact = "Higher values give you longer to land the charge.")
    long windowMillis = 3_000L;
    @ConfigDoc(value = "Share of Lancer's full charge damage the hit deals at levels 1, 2 and 3.", impact = "Higher values make the charge hit harder.")
    double[] chargeShareByLevel = {0.5D, 0.75D, 1D};
  }
}
