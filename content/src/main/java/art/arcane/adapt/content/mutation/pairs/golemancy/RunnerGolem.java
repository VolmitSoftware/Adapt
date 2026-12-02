package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Golemancy leading Architect, third ability: when the stack in your hand runs out while you build, a Gatherer golem
 * nearby brings a matching stack from its home chest.
 */
public final class RunnerGolem extends PairAbility<RunnerGolem.Config> {
  public RunnerGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef placed = e.itemInHand();
    if (e.isCancelled() || placed == null || placed.isEmpty() || placed.amount() > 1 || getActiveLevel(e.player()) <= 0) {
      return;
    }
    fire(e.player(), null, e.block().center(), false, placed.type());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id type = context(Id.class);
    PlayerRef player = use.player();
    if (type == null) {
      return Outcome.MISSED;
    }
    for (GolemHandle golem : Golems.near(player, byLevel(getConfig().radiusByLevel, use.level()),
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GATHERER))) {
      InventoryRef chest = Golems.homeChest(golem);
      int slot = chest == null ? -1 : chest.first(type);
      if (slot < 0) {
        continue;
      }
      ItemRef stack = chest.item(slot);
      chest.clear(slot);
      boolean flown = FlyInPort.current().fly(stack.copy(), golem.entity().location().add(0, 1, 0), player, FlyInSpec.SINGLE);
      if (flown) {
        LayerPort.current().show(golem.entity(), LayerSpec.of(GolemancyDeclarations.LAYER_CARRIED).item(stack.copy()).forTicks(10));
      }
      List<ItemRef> left = player.inventory().addItem(stack);
      for (ItemRef rest : left) {
        player.world().dropItemNaturally(player.location().position(), rest);
      }
      Vec3 path = player.location().position().subtract(golem.entity().location().position());
      if (!flown) {
        fx(golem.entity().location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).line(Particles.END_ROD, path.x(), path.y(), path.z(), 12);
      }
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("When the stack in your hand runs out while you build, a nearby Gatherer brings a matching stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a Gatherer answers at levels 1, 2 and 3.", impact = "Higher values reach farther golems.")
    double[] radiusByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 12_000L, 6_000L};
    }
  }
}
