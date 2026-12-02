package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Golemancy, first ability: when your Harvester golems are near a Harvest Moon sweep they come to the
 * field and carry its produce to your nearest Deposit Node.
 */
public final class HarvestCrew extends PairAbility<HarvestCrew.Config> implements HarvestMoon.SweepHook {
  public HarvestCrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().callRadiusByLevel, level), 0), 1);
  }

  @Override
  public boolean takesProduce(PlayerRef p) {
    return getActiveLevel(p) > 0 && usable();
  }

  @Override
  public List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce) {
    if (produce.isEmpty() || getActiveLevel(p) <= 0) {
      return produce;
    }
    Delivery delivery = new Delivery(target, produce);
    fire(p, null, target.center(), farmed, delivery);
    return delivery.left;
  }

  @Override
  public Outcome run(BlockUse use) {
    Delivery delivery = context(Delivery.class);
    PlayerRef player = use.player();
    if (delivery == null) {
      return Outcome.MISSED;
    }
    Loc field = delivery.target.center();
    List<GolemHandle> crew = HerbalismG5Parts.harvesters(player, field, byLevel(getConfig().callRadiusByLevel, use.level()),
        getConfig().maxGolems);
    BlockRef node = crew.isEmpty() ? null : HerbalismG5Parts.depositNode(this, player, field, getConfig().depositRadius);
    InventoryRef deposit = node == null ? null : NodeContainers.inventory(node).orElse(null);
    if (deposit == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> left = new ArrayList<>();
    for (ItemRef item : delivery.left) {
      left.addAll(deposit.addItem(item));
    }
    ItemRef shown = delivery.produce.isEmpty() ? null : delivery.produce.getFirst().copy();
    delivery.left = left;
    for (GolemHandle golem : crew) {
      MobRef body = golem.entity();
      if (body != null && body.isValid()) {
        body.pathTo(field, 1.0D);
        if (shown == null || !carry(body, shown, node)) {
          fx(body.location().add(0D, 1D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
              .particle(Particles.HAPPY_VILLAGER, 4, 0, 0.4D, 0, 0.4D, 0.02D);
        }
      }
    }
    return Outcome.INSTANT;
  }

  /**
   * Where clients draw golem layers, the produce rides on the golem as cargo from the field to the Deposit Node and
   * leaves its pack when it gets there.
   */
  private boolean carry(MobRef body, ItemRef produce, BlockRef node) {
    LayerPort layers = LayerPort.current();
    if (!layers.available() || !layers.show(body, LayerSpec.of(GolemancyDeclarations.LAYER_PACK).item(produce)
        .value(100).forTicks(getConfig().carryTicks))) {
      return false;
    }
    AdaptApi.scheduler().runEntity(body, () -> {
      if (body.isValid()) {
        body.pathTo(node.center(), 1.0D);
      }
    }, Math.max(1L, getConfig().carryTicks / 3L));
    return true;
  }

  private static final class Delivery {
    private final BlockRef target;
    private final List<ItemRef> produce;
    private List<ItemRef> left;

    private Delivery(BlockRef target, List<ItemRef> produce) {
      this.target = target;
      this.produce = List.copyOf(produce);
      this.left = produce;
    }
  }

  @ConfigDescription("Harvester golems near a Harvest Moon sweep come to the field and carry its produce to your Deposit Node.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from the sweep Harvester golems answer at levels 1, 2 and 3, in blocks.", impact = "Higher values call golems from further off.")
    double[] callRadiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How far from the sweep a Deposit Node may be, in blocks.", impact = "Higher values reach nodes further from the field.")
    double depositRadius = 48D;
    @ConfigDoc(value = "Most golems that come to one sweep.", impact = "Lower values keep each sweep's work small.")
    int maxGolems = 8;
    @ConfigDoc(value = "How long carried produce shows on a golem walking it to the node, in ticks.", impact = "Higher values keep the cargo on the golem longer.")
    int carryTicks = 120;
  }
}
