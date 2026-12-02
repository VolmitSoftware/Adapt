package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridents;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Trag'oul, first ability: a thrown trident hit heals you, twice as much in rain, and recalls sooner. */
public final class LeechingTrident extends PairAbility<LeechingTrident.Config> {
  public LeechingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || e.damage() <= 0D
        || getActiveLevel(player) <= 0 || player.health() >= player.maxHealth()) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double heal = e.damage() * byLevel(getConfig().shareByLevel, use.level())
        * (SeaborneWet.isRainingOn(player) ? getConfig().rainMultiplier : 1D);
    heal = Math.min(heal, Math.min(getConfig().maxHealPerHit, player.maxHealth() - player.health()));
    if (heal <= 0D) {
      return Outcome.MISSED;
    }
    player.heal(heal);
    if (e.damager() instanceof ProjectileRef trident) {
      SeaborneTridents.release(trident);
    }
    cue(player.location().add(0D, 1D, 0D),
        new FxCue(SeaborneDeclarations.Cues.BLOOD_RETURN, FxArgs.builder().entity("target", player.uuid()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 2, 0D, 0.3D, 0D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Thrown trident hits heal you for part of their damage, twice as much in rain, and turn the trident home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a thrown hit's damage healed at levels 1, 2 and 3.", impact = "Higher values heal more per hit.")
    double[] shareByLevel = {0.1D, 0.15D, 0.25D};
    @ConfigDoc(value = "Healing multiplier while rain falls on you.", impact = "Higher values heal more in rain.")
    double rainMultiplier = 2D;
    @ConfigDoc(value = "Most health one hit can heal.", impact = "Higher values let big hits heal more.")
    double maxHealPerHit = 6D;
  }
}
