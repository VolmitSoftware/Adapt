package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.Compaction;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Kinetics leading Crafting, second ability: a spear lunge sweeps up drops along its path, and from level 2 packs them. */
public final class SweepLunge extends PairAbility<SweepLunge.Config> {
  private static final Id CUE_SWEEP = Id.adapt("kinetics/sweep_lunge");
  private static final int MAX_ITEMS = 32;
  private final Compaction compaction = new Compaction(this);

  public SweepLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef p && getActiveLevel(p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    double reach = byLevel(getConfig().reachByLevel, use.level());
    boolean pack = use.level() >= 2;
    cue(p.location(), new FxCue(CUE_SWEEP, KineticsKit.args(this).number("radius", reach).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    AtomicInteger swept = new AtomicInteger(sweep(p, reach));
    for (int tick = 1; tick <= getConfig().sweepTicks; tick++) {
      boolean last = tick == getConfig().sweepTicks;
      AdaptApi.scheduler().runEntity(p, () -> {
        if (p.isOnline()) {
          swept.addAndGet(sweep(p, reach));
          if (last && pack && swept.get() > 0) {
            compaction.compact(p);
          }
        }
      }, tick);
    }
    return Outcome.lasting(p, getConfig().sweepTicks);
  }

  private int sweep(PlayerRef p, double reach) {
    Loc at = p.location();
    List<EntityRef> drops = at.world().entitiesIn(Box.around(at.add(0D, 0.5D, 0D).position(), reach, 1D, reach),
        (EntityRef entity) -> entity instanceof ItemEntityRef item && item.canPlayerPickup() && canSnatchItem(p, item));
    int swept = 0;
    for (EntityRef entity : drops) {
      if (swept >= MAX_ITEMS) {
        break;
      }
      ItemEntityRef drop = (ItemEntityRef) entity;
      ItemRef item = drop.item();
      if (FlyInPort.current().available()) {
        FlyInPort.current().fly(item, drop.location(), p, FlyInSpec.SINGLE);
      }
      List<ItemRef> left = p.inventory().addItem(item.copy());
      if (left.isEmpty()) {
        drop.remove();
      } else {
        drop.setItem(left.get(0));
      }
      swept++;
    }
    return swept;
  }

  @ConfigDescription("A spear lunge scoops up dropped items along its path, and from level 2 packs full stacks with Compactor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pickup reach either side of you at levels 1, 2 and 3, in blocks.", impact = "Higher values sweep a wider path.")
    double[] reachByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks the sweep keeps picking up after the lunge starts.", impact = "Higher values cover the whole dash.")
    int sweepTicks = 8;
  }
}
