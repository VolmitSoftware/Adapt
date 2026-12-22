package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * A distant kill doubles Field Notes credit. The archer can spot and pursue nearby members of the same species.
 */
public final class DistantLessons extends PairAbility<DistantLessons.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final GlowLayer STUDIED = new GlowLayer(Id.adapt("glow/distant_lessons"), 405);

  public DistantLessons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, distance(level), 1);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 2);
    statLore(v, byLevel(getConfig().durationTicksByLevel, level) / 20, 3);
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
    revealGroup(use, species);
    cue(player, new FxCue(DiscoveryDeclarations.CUE_FIELD_NOTES, FxArgs.builder().entity("viewer", player.uuid()).id("species", species)
        .flag("doubled", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  private void revealGroup(BlockUse use, Id species) {
    Loc center = use.center();
    int radius = Math.max(0, byLevel(getConfig().radiusByLevel, use.level()));
    int ticks = byLevel(getConfig().durationTicksByLevel, use.level());
    int remaining = getConfig().maxTargets;
    if (radius == 0 || ticks <= 0 || remaining <= 0) {
      return;
    }
    for (EntityRef near : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(near instanceof LivingRef mob) || mob instanceof PlayerRef || !species.equals(mob.type())
          || mob.isDead() || !mob.isValid() || use.target() != null && use.target().uuid().equals(mob.uuid())
          || mob.location().distanceSquared(center) > (double) radius * radius
          || TargetRules.isBoss(mob) || TargetRules.claimed(mob) || !TargetRules.harmable(this, use.player(), mob)) {
        continue;
      }
      ViewerGlowPort.current().setFor(STUDIED, mob, use.player(), SkillMaterial.DISCOVERY_GLINT, ticks);
      mob.addEffect(EffectInstance.of(SLOWNESS, ticks, 1));
      if (--remaining == 0) {
        break;
      }
    }
  }

  int distance(int level) {
    return Math.max(1, byLevel(getConfig().distanceByLevel, level));
  }

  @ConfigDescription("A distant bow kill doubles Field Notes credit and reveals and slows nearby creatures of the same species.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance a kill needs at levels 1, 2 and 3, in blocks.", impact = "Lower values count closer shots.")
    int[] distanceByLevel = {30, 25, 20};
    @ConfigDoc(value = "Search radius around the kill at levels 1, 2 and 3, in blocks.", impact = "Larger values reveal a wider group.")
    int[] radiusByLevel = {8, 12, 16};
    @ConfigDoc(value = "Duration of the outline and Slowness II at levels 1, 2 and 3, in ticks.", impact = "More time to line up a follow-up shot.")
    int[] durationTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Most creatures revealed by a single kill.", impact = "Higher values mark larger groups.")
    int maxTargets = 8;
  }
}
