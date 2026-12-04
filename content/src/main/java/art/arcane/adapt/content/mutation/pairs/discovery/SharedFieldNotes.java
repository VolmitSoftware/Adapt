package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Golemancy, first ability: your Field Notes damage bonus against each species applies to your
 * golems' hits too, and from level 2 a golem's first kill of a new species pays you its bounty.
 */
public final class SharedFieldNotes extends PairAbility<SharedFieldNotes.Config> {
  public SharedFieldNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
    statLore(v, level >= getConfig().bountyFromLevel ? "+" : "-", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef owner = owner(PairGolems.of(e.damager()));
    PlayerProfile data = owner == null ? null : getPlayer(owner);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (data == null || level <= 0 || !usable() || !PairFinds.notesActive(owner)) {
      return;
    }
    double bonus = SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) * share(level);
    if (bonus > 0D) {
      e.setDamage(e.damage() + bonus);
      cue(victim, FxCue.of(DiscoveryDeclarations.CUE_INK_SLASH), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter ignored) -> {
      });
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef owner = e.platformCancelled() || victim instanceof PlayerRef ? null
        : owner(PairGolems.of(e.causingEntity() != null ? e.causingEntity() : e.directDamager()));
    PlayerProfile data = owner == null ? null : getPlayer(owner);
    if (data != null && getActiveLevel(owner) >= getConfig().bountyFromLevel
        && SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) <= 0D) {
      fire(owner, victim, victim.location(), Mutations.farmed(owner, victim), victim.type());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id species = context(Id.class);
    if (species == null) {
      return Outcome.MISSED;
    }
    PairFinds.creditKill(use.player(), species, use.center());
    return Outcome.INSTANT;
  }

  private static @Nullable PlayerRef owner(@Nullable GolemHandle golem) {
    PlayerRef player = golem == null || golem.owner() == null ? null : AdaptApi.platform().host().player(golem.owner());
    return player != null && player.isOnline() ? player : null;
  }

  double share(int level) {
    return Math.max(0D, byLevel(getConfig().shareByLevel, level));
  }

  @ConfigDescription("Your Field Notes bonus applies to your golems' hits, and their first kills of a species pay you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Field Notes bonus your golems get at levels 1, 2 and 3.", impact = "Higher values make golems hit known species harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "The level from which a golem's first kill of a species pays you its bounty.", impact = "Lower values pay the bounty sooner.")
    int bountyFromLevel = 2;
  }
}
