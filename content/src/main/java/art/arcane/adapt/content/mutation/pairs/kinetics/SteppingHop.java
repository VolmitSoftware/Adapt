package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kinetics leading Architect, second ability: at the top of a sneak hop a scaffold block appears under your feet. */
public final class SteppingHop extends PairAbility<SteppingHop.Config> {
  private static final long CLIMB_MILLIS = 10_000L;
  private final Map<UUID, Climb> climbs = playerState();

  public SteppingHop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().lifeTicks * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (!p.isSneaking() || getActiveLevel(p) <= 0 || !placeable(p.inventory().mainHand())
        || KineticsKit.learned(KineticsMoonJump.ID, p) <= 0 || KineticsKit.learned(ArchitectScaffolder.ID, p) <= 0) {
      return;
    }
    Climb climb = climbs.get(p.uuid());
    if (climb != null && climb.left() > 0 && climb.until() >= System.currentTimeMillis()) {
      AdaptApi.scheduler().runEntity(p, () -> step(p), getConfig().peakTicks);
    } else {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    climbs.put(p.uuid(), new Climb(byLevel(getConfig().blocksByLevel, use.level()), System.currentTimeMillis() + CLIMB_MILLIS));
    AdaptApi.scheduler().runEntity(p, () -> step(p), getConfig().peakTicks);
    return Outcome.INSTANT;
  }

  private void step(PlayerRef p) {
    Climb climb = climbs.get(p.uuid());
    ItemRef hand = p.inventory().mainHand();
    if (climb == null || climb.left() <= 0 || !p.isOnline()) {
      return;
    }
    BlockRef under = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    if (!under.isAir() || !placeable(hand) || !canBlockPlace(p, under.location())) {
      return;
    }
    Id type = hand.type();
    under.setType(type, true);
    ItemRef refund = hand.copyWithAmount(1);
    hand.setAmount(hand.amount() - 1);
    p.inventory().setMainHand(hand.amount() > 0 ? hand : AdaptApi.platform().host().items().empty());
    if (climb.left() <= 1) {
      climbs.remove(p.uuid());
    } else {
      climbs.put(p.uuid(), new Climb(climb.left() - 1, climb.until()));
    }
    AdaptApi.scheduler().runAt(under.location(), () -> {
      if (type.equals(under.type())) {
        under.setType(Id.minecraft("air"), true);
        ArchitectScaffolder.restitute(p, under.location(), List.of(refund), () -> { });
      }
    }, getConfig().lifeTicks);
  }

  private static boolean placeable(ItemRef item) {
    return item != null && !item.isEmpty() && AdaptApi.platform().host().items().isBlock(item.type());
  }

  private record Climb(int left, long until) {
  }

  @ConfigDescription("At the top of a Moon Jump sneak hop, a scaffold block from the stack you hold appears under your feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks per climb at levels 1, 2 and 3.", impact = "Higher values let you climb higher.")
    int[] blocksByLevel = {3, 5, 8};
    @ConfigDoc(value = "Ticks after the hop that the block appears, near the peak.", impact = "Tune to the hop height.")
    int peakTicks = 8;
    @ConfigDoc(value = "Ticks a stepping block lasts before it comes back to you.", impact = "Higher values leave the stairs up longer.")
    int lifeTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
