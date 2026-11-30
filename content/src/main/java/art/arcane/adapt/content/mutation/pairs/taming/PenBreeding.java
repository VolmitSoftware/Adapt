package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamingStableHand;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.event.entity.EntityTameEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Taming leading Architect, second ability: animals you tame or breed inside a fenced pen you built get a stronger
 * Stable Hand bias.
 */
public final class PenBreeding extends PairAbility<PenBreeding.Config> {
  private static final Id SPEED_KEY = Id.adapt("signature-pen-breeding-speed");
  private static final Id JUMP_KEY = Id.adapt("signature-pen-breeding-jump");
  private static final Id HEALTH_KEY = Id.adapt("signature-pen-breeding-health");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

  public PenBreeding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTameEvent e) {
    if (e.owner() != null && getActiveLevel(e.owner()) > 0 && penned(e.entity().location())) {
      fire(e.owner(), null, e.entity().location(), false, e.entity());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityBreedEvent e) {
    if (e.breeder() instanceof PlayerRef player && getActiveLevel(player) > 0 && penned(e.child().location())) {
      fire(player, null, e.child().location(), false, e.child());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef animal = context(LivingRef.class);
    TamingStableHand hand = PairAbility.owned(TamingStableHand.ID, TamingStableHand.class);
    int handLevel = PetEvents.level(TamingStableHand.ID, use.player());
    if (animal == null || hand == null || handLevel <= 0) {
      return Outcome.MISSED;
    }
    double extra = hand.getBias(handLevel) * (byLevel(getConfig().multiplierByLevel, use.level()) - 1D);
    AdaptApi.scheduler().runEntity(animal, () -> {
      add(animal, Attributes.MOVEMENT_SPEED, SPEED_KEY, extra);
      add(animal, Attributes.JUMP_STRENGTH, JUMP_KEY, extra);
      if (add(animal, Attributes.MAX_HEALTH, HEALTH_KEY, extra)) {
        animal.setHealth(animal.maxHealth());
      }
    }, 2L);
    fx(animal.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player()).burst(Particles.HAPPY_VILLAGER, 6, 0.4D);
    return Outcome.INSTANT;
  }

  private static boolean add(LivingRef animal, Id attribute, Id key, double amount) {
    return animal.isValid() && animal.hasAttribute(attribute) && amount > 0D
        && animal.setModifier(attribute, new AttributeMod(key, amount, AttributeOperation.ADD_MULTIPLIED_BASE));
  }

  /** Whether placed fences stand on at least three sides of {@code at} within the pen reach. */
  private boolean penned(Loc at) {
    int walls = 0;
    for (int[] side : SIDES) {
      if (fenceOn(at, side[0], side[1])) {
        walls++;
      }
    }
    return walls >= getConfig().sidesNeeded;
  }

  private boolean fenceOn(Loc at, int dx, int dz) {
    for (int step = 1; step <= getConfig().penReach; step++) {
      for (int dy = 0; dy <= 1; dy++) {
        BlockRef block = at.world().blockAt(at.blockX() + (dx * step), at.blockY() + dy, at.blockZ() + (dz * step));
        String path = block.type().path();
        if ((path.endsWith("_fence") || path.endsWith("_fence_gate") || path.endsWith("_wall")) && Mutations.farmed(block)) {
          return true;
        }
      }
    }
    return false;
  }

  @ConfigDescription("Animals tamed or bred inside a pen you built get a stronger Stable Hand bias.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on Stable Hand's bias at levels 1, 2 and 3.", impact = "Higher values breed better animals.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Farthest a pen fence may stand from the animal on each side, in blocks.", impact = "Higher values allow larger pens.")
    int penReach = 8;
    @ConfigDoc(value = "Sides out of four that must meet a placed fence.", impact = "Higher values need a fuller pen.")
    int sidesNeeded = 3;
  }
}
