package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Herbalism leading Kinetics, first ability: landing on farmland from a height harvests and replants the ripe crops
 * around you as Harvest Moon does.
 */
public final class StompHarvest extends PairAbility<StompHarvest.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");

  public StompHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("farmland"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallBlocksByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().radiusByLevel, level), 2);
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || player.fallDistance() < byLevel(getConfig().fallBlocksByLevel, level)
        || HerbalismParts.level(HarvestMoon.ID, player) <= 0) {
      return;
    }
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef ground = FARMLAND.equals(feet.type()) ? feet : feet.relative(0, -1, 0);
    if (FARMLAND.equals(ground.type())) {
      fire(player, null, ground.relative(0, 1, 0).location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Adaptation<?> moon = HerbalismParts.parent(HarvestMoon.ID);
    if (moon == null || use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef center = use.at().world().blockAt(use.at());
    List<BlockRef> crops = HerbalismG1Parts.matureAround(center, byLevel(getConfig().radiusByLevel, use.level()));
    int harvested = 0;
    for (BlockRef crop : crops) {
      if (harvested < getConfig().maxCrops
          && HerbalismG1Parts.harvest(moon, player, crop, player.inventory().mainHand(), null)) {
        harvested++;
      }
    }
    if (harvested <= 0) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    if (!ExcavationFidelity.shock(center.center(), radius, 0.3D, 8, player)) {
      fx(center.center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .ring(Particles.COMPOSTER, radius, 16, 0.1D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Landing on farmland from a height harvests and replants the ripe crops around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Least fall that harvests at levels 1, 2 and 3, in blocks.", impact = "Lower values harvest from smaller hops.")
    double[] fallBlocksByLevel = {6D, 5D, 4D};
    @ConfigDoc(value = "Harvest reach around the landing at levels 1, 2 and 3, in blocks.", impact = "Higher values clear more of the field.")
    int[] radiusByLevel = {3, 4, 5};
    @ConfigDoc(value = "Most crops one landing harvests.", impact = "Lower values bound the work per landing.")
    int maxCrops = 121;
  }
}
