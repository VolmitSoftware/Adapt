package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSiphon;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Discovery leading Trag'oul, second ability: against species you have a Field Notes bonus on, Soul Siphon heals you
 * more. In a mutated Trag'oul line the siphon is Crimson Tide's, which stands in for Soul Siphon.
 */
public final class LearnedBleeding extends PairAbility<LearnedBleeding.Config> {
  private final TragoulSiphon siphon = new TragoulSiphon(this, playerState(), this::extraHealPercent,
      (int level) -> getConfig().healCapPerSecond, (PlayerRef player, double healed) ->
          fx(player, FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
              .particle(Particles.dustTransition(Rgb.of(0xBA2140), Rgb.of(0xFFD982), 0.6F), 3, 0, 1D, 0, 0.23D, 0.015D));

  public LearnedBleeding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(bonus(level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    PlayerProfile data = attacker == null ? null : getPlayer(attacker);
    if (data == null || getActiveLevel(attacker) <= 0 || !usable() || Mutations.farmed(attacker, victim)
        || tideLevel(attacker) <= 0 || SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) <= 0D) {
      return;
    }
    siphon.capture(e);
  }

  /** Passive: the extra healing runs through the siphon, not a fired run. */
  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  double extraHealPercent(int level) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    return tide == null ? 0D : tide.getHealPercent(1) * bonus(level);
  }

  private static int tideLevel(PlayerRef player) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    return tide == null ? 0 : tide.getActiveLevel(player);
  }

  @Override
  public void unregister() {
    siphon.stop();
    super.unregister();
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().bonusByLevel, level));
  }

  @ConfigDescription("Against species you have a Field Notes bonus on, Soul Siphon heals you more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra siphon healing at levels 1, 2 and 3, as a share of the siphon's own.", impact = "Higher values heal more against known species.")
    double[] bonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Most extra health healed per second.", impact = "Lower values limit healing from rapid hits.")
    double healCapPerSecond = 2D;
  }
}
