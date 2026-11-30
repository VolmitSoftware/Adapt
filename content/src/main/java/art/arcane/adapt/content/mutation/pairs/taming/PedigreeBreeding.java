package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Discovery, first ability: when you breed animals, the young take after the best speed, jump and
 * health of either parent, as Insight would show them, before Stable Hand's bias is added.
 */
public final class PedigreeBreeding extends PairAbility<PedigreeBreeding.Config> {
  private static final Id[] TRAITS = {Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.MAX_HEALTH};

  public PedigreeBreeding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_carrot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().gapShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityBreedEvent e) {
    if (e.breeder() instanceof PlayerRef player && getActiveLevel(player) > 0
        && PetEvents.level(DiscoveryInsight.ID, player) > 0) {
      fire(player, null, e.child().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityBreedEvent e = context(EntityBreedEvent.class);
    if (e == null || e.mother() == null || e.father() == null) {
      return Outcome.MISSED;
    }
    LivingRef child = e.child();
    double share = byLevel(getConfig().gapShareByLevel, use.level());
    boolean raised = false;
    for (Id trait : TRAITS) {
      if (!child.hasAttribute(trait) || !e.mother().hasAttribute(trait) || !e.father().hasAttribute(trait)) {
        continue;
      }
      double best = Math.max(e.mother().attributeBase(trait), e.father().attributeBase(trait));
      double own = child.attributeBase(trait);
      if (best > own) {
        child.setAttributeBase(trait, own + ((best - own) * share));
        raised = true;
      }
    }
    if (!raised) {
      return Outcome.MISSED;
    }
    child.setHealth(child.maxHealth());
    fx(child.location().add(0, 0.6D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player()).burst(Particles.HEART, 3, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bred young take after the better parent's speed, jump and health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the gap to the better parent the young close, at levels 1, 2 and 3.", impact = "Higher values breed closer to the best parent.")
    double[] gapShareByLevel = {0.5D, 0.75D, 1D};
  }
}
