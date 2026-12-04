package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Discovery leading Ranged, third ability: a bow kill from far away banks twice the Field Notes progress for that
 * species.
 */
public final class DistantLessons extends PairAbility<DistantLessons.Config> {
  public DistantLessons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, distance(level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = SpeciesNotes.notedKiller(victim);
    if (e.platformCancelled() || killer == null || !(e.directDamager() instanceof ProjectileRef arrow)
        || !(arrow.shooter() instanceof PlayerRef shooter) || !shooter.uuid().equals(killer.uuid())) {
      return;
    }
    int level = getActiveLevel(killer);
    if (level > 0 && victim.location().sameWorld(killer.location())
        && victim.location().distanceSquared(killer.location()) >= (double) distance(level) * distance(level)) {
      fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), victim.type());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id species = context(Id.class);
    if (species == null || !PairFinds.notesActive(use.player())) {
      return Outcome.MISSED;
    }
    PairFinds.creditKill(use.player(), species, use.center());
    PlayerRef player = use.player();
    cue(player, new FxCue(DiscoveryDeclarations.CUE_FIELD_NOTES, FxArgs.builder().entity("viewer", player.uuid()).id("species", species)
        .flag("doubled", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  int distance(int level) {
    return Math.max(1, byLevel(getConfig().distanceByLevel, level));
  }

  @ConfigDescription("A bow kill from far away banks twice the Field Notes progress for that species.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance a kill needs at levels 1, 2 and 3, in blocks.", impact = "Lower values count closer shots.")
    int[] distanceByLevel = {30, 25, 20};
  }
}
