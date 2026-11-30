package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Architect leading Stealth, third ability: a Brickbat that lands without hitting anything makes a noise where it falls,
 * and nearby hostiles that are not after you walk over to look.
 */
public final class ThrownDistraction extends PairAbility<ThrownDistraction.Config> {
  public ThrownDistraction(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lureByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BrickbatHits.Throw hit = BrickbatHits.of(e);
    if (hit != null && hit.target() == null && e.hitEntity() == null && getActiveLevel(hit.thrower()) > 0) {
      fire(hit.thrower(), null, hit.impact(), false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrickbatHits.Throw hit = context(BrickbatHits.Throw.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    Loc spot = hit.impact();
    double reach = byLevel(getConfig().lureByLevel, use.level());
    int lured = 0;
    for (EntityRef entity : spot.world().entitiesIn(Box.around(spot.position(), reach, 4D, reach),
        (EntityRef candidate) -> candidate.has(EntityTrait.ENEMY))) {
      if (lured >= getConfig().maxLured) {
        break;
      }
      if (entity instanceof MobRef mob && (mob.target() == null || !mob.target().uuid().equals(use.player().uuid()))) {
        AdaptApi.scheduler().runEntity(mob, () -> {
          mob.setTarget(null);
          mob.pathTo(spot, 1.0D);
        });
        lured++;
      }
    }
    fx(spot, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, use.player()).sound(Sounds.BLOCK_STONE_HIT, 1.0F, 0.6F);
    return lured > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A Brickbat landing on empty ground lures nearby hostiles to the spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the noise lures hostiles at levels 1, 2 and 3, in blocks.", impact = "Higher values pull mobs from farther.")
    double[] lureByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most hostiles one throw lures.", impact = "Higher values move more mobs at more cost.")
    int maxLured = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
