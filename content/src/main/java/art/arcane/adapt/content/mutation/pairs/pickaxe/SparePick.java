package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemHomeChest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Pickaxes leading Golemancy, third ability: when your pickaxe is about to break, your nearest copper or Gatherer
 * golem brings you a spare pickaxe from its home chest.
 */
public final class SparePick extends PairAbility<SparePick.Config> {
  public SparePick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemRadiusByLevel, level), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(item) || !item.isSimilar(player.inventory().mainHand())
        || item.maxDamage() - item.damage() - e.damage() > getConfig().lowDurability) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    GolemHandle golem = OwnedGolems.nearest(player, player.location(), byLevel(getConfig().golemRadiusByLevel, use.level()),
        (GolemHandle handle) -> fetcher(handle) && homeChest(player.world(), handle) != null);
    InventoryRef chest = golem == null ? null : homeChest(player.world(), golem);
    if (chest == null) {
      return Outcome.MISSED;
    }
    int slot = SparePickPull.bestSpare(chest, getConfig().minimumDurability);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef spare = chest.item(slot).copy();
    chest.clear(slot);
    if (FlyInPort.current().available()) {
      FlyInPort.current().fly(spare.copy(), golem.entity().location().add(0, 1, 0), player, new FlyInSpec(1, 14, 0.8D, null));
    }
    for (ItemRef left : player.inventory().addItem(spare)) {
      player.world().dropItem(player.location().position(), left);
    }
    cue(golem.entity().location().add(0, 1, 0), new FxCue(PickaxesDeclarations.CUE_SPARE_TOSS, FxArgs.builder()
            .vector("to", player.location().position().add(0D, 1D, 0D)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
          Looks.tetherRig(this, golem.entity().location().add(0, 1, 0), player.location().add(0D, 1D, 0D), 10,
              new Rgb(216, 132, 88), FxKind.AESTHETIC, player);
          fallback.sound(Sounds.ENTITY_COPPER_GOLEM_ITEM_DROP, 0.6F, 1.2F);
        });
    return Outcome.INSTANT;
  }

  static boolean fetcher(GolemHandle golem) {
    return golem.body() == GolemBody.COPPER || golem.state().cores().contains(GolemCoreType.GATHERER);
  }

  static @Nullable InventoryRef homeChest(WorldRef world, GolemHandle golem) {
    GolemAnchor anchor = golem.state().homeChest();
    return anchor == null || !anchor.world().equals(world.uid()) ? null : GolemHomeChest.inventory(golem);
  }

  @ConfigDescription("When your pickaxe is about to break, a copper or Gatherer golem brings a spare from its home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability left on your pickaxe at or below which a spare is fetched.", impact = "Higher values fetch the spare earlier.")
    int lowDurability = 10;
    @ConfigDoc(value = "Blocks to the golem at levels 1, 2 and 3.", impact = "Higher values reach golems farther away.")
    int[] golemRadiusByLevel = {32, 48, 64};
    @ConfigDoc(value = "Durability a spare pickaxe needs left to be brought.", impact = "Higher values skip nearly worn spares.")
    int minimumDurability = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{180_000L, 120_000L, 60_000L};
    }
  }
}
