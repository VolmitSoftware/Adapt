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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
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
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Taming leading Architect, second ability: animals you tame or breed inside a fenced pen you built get a stronger
 * Stable Hand bias.
 */
public final class PenBreeding extends PairAbility<PenBreeding.Config> {
  private static final Id SPEED_KEY = Id.adapt("signature-pen-breeding-speed");
  private static final Id JUMP_KEY = Id.adapt("signature-pen-breeding-jump");
  private static final Id HEALTH_KEY = Id.adapt("signature-pen-breeding-health");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private static final String PEN_CHANNEL = "taming/pen";
  private static final Rgb PEN_GLOW = Rgb.of(0x9BE37A);
  private static final int GLOW_TICKS = 30;
  private static final int MAX_GLOWS = 48;

  public PenBreeding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
    requires(TamingStableHand.ID);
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
    if (!glow(use.player(), animal.location())) {
      fx(animal.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player()).burst(Particles.HAPPY_VILLAGER, 6, 0.4D);
    }
    return Outcome.INSTANT;
  }

  private static boolean add(LivingRef animal, Id attribute, Id key, double amount) {
    return animal.isValid() && animal.hasAttribute(attribute) && amount > 0D
        && animal.setModifier(attribute, new AttributeMod(key, amount, AttributeOperation.ADD_MULTIPLIED_BASE));
  }

  /** Lights the pen's fence line around {@code at} for {@code owner} alone; false where the owner draws no marks. */
  private boolean glow(PlayerRef owner, Loc at) {
    List<BlockRef> line = new ArrayList<>();
    for (int[] side : SIDES) {
      BlockRef post = fence(at, side[0], side[1]);
      if (post == null) {
        continue;
      }
      line.add(post);
      for (int sign = -1; sign <= 1; sign += 2) {
        for (int step = 1; step <= getConfig().penReach && line.size() < MAX_GLOWS; step++) {
          BlockRef next = post.world().blockAt(post.x() + (side[1] * step * sign), post.y(), post.z() + (side[0] * step * sign));
          if (!fenceLike(next)) {
            break;
          }
          line.add(next);
        }
      }
    }
    boolean drawn = false;
    for (BlockRef block : line) {
      drawn |= GuardFx.ghost(PEN_CHANNEL, block.pos().toString(), owner, block.location(), block.type(), PEN_GLOW, GLOW_TICKS);
    }
    return drawn;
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
    return fence(at, dx, dz) != null;
  }

  /** The nearest placed fence, gate or wall from {@code at} along the side, or null. */
  private @Nullable BlockRef fence(Loc at, int dx, int dz) {
    for (int step = 1; step <= getConfig().penReach; step++) {
      for (int dy = 0; dy <= 1; dy++) {
        BlockRef block = at.world().blockAt(at.blockX() + (dx * step), at.blockY() + dy, at.blockZ() + (dz * step));
        if (fenceLike(block)) {
          return block;
        }
      }
    }
    return null;
  }

  private static boolean fenceLike(BlockRef block) {
    String path = block.type().path();
    return (path.endsWith("_fence") || path.endsWith("_fence_gate") || path.endsWith("_wall")) && Mutations.farmed(block);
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
