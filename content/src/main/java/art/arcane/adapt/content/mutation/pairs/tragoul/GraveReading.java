package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * TragOul leading Discovery, first ability: the first kill of a species you have never killed banks a larger Field
 * Notes bounty against it, and from level 2 always drops a Bone Harvest globe.
 */
public final class GraveReading extends PairAbility<GraveReading.Config> {
  private static final Id PAGE = Id.minecraft("paper");

  public GraveReading(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bountyByLevel, level), 2), 1);
    statLore(v, onOff(level >= getConfig().globeLevel), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.entity() instanceof PlayerRef || GolemKillCredit.isGolemKill(e.entity())
        || getActiveLevel(killer) <= 0 || LanceShots.level(killer, DiscoveryFieldNotes.ID) <= 0) {
      return;
    }
    PlayerProfile profile = getPlayer(killer);
    if (profile != null && SpeciesNotes.bankedBonus(profile, e.entity().type(), Double.MAX_VALUE) <= 0D) {
      fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    PlayerRef player = use.player();
    PlayerProfile profile = getPlayer(player);
    if (death == null || profile == null) {
      return Outcome.MISSED;
    }
    Id species = death.entity().type();
    double extra = getConfig().bonusPerKill * Math.max(0D, byLevel(getConfig().bountyByLevel, use.level()) - 1D);
    AdaptApi.scheduler().runEntity(player, () -> SpeciesNotes.record(profile, species, extra, Double.MAX_VALUE), 1);
    LivingRef corpse = death.entity();
    Loc page = corpse.location().add(0D, corpse.height() * 0.5D, 0D);
    if (TragoulCues.flyIn(AdaptApi.platform().host().items().create(PAGE), page, player)) {
      TragoulCues.play(this, corpse.location(), TragOulDeclarations.CUE_GRAVE_PAGE, FxArgs.EMPTY,
          FxPriority.TRANSITION, player, (FxEmitter ignored) -> {
          });
    }
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    if (use.level() >= getConfig().globeLevel && harvest != null && harvest.isEnabled()) {
      harvest.dropGlobe(player, death.entity().location(), ThreadLocalRandom.current().nextBoolean(),
          Math.max(1, LanceShots.level(player, TragoulBoneHarvest.ID)));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your first kill of a new species banks a larger Field Notes bounty and, from level 2, drops a globe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Field Notes bounty on the first kill of a species, as a multiple of the usual, at levels 1, 2 and 3.", impact = "Higher values bank more damage against new species.")
    double[] bountyByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "The usual Field Notes damage bonus banked per kill, which the bounty multiplies.", impact = "Keep it equal to Field Notes' own bonus per kill.")
    double bonusPerKill = 0.15D;
    @ConfigDoc(value = "Lowest level at which the first kill always drops a Bone Harvest globe.", impact = "Lower values bring the globe sooner.")
    int globeLevel = 2;
  }
}
