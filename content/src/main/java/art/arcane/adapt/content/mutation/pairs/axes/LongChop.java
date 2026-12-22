package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Axes leading Rift, second ability: right-click a log column you are looking at from a distance with an axe, and its
 * top log comes off through the void into your inventory, as Axe Chop would take it up close.
 */
public final class LongChop extends PairAbility<LongChop.Config> {
  private static final Id AIR = Id.minecraft("air");

  public LongChop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  protected void onRuntimeActivated() {
    AxesKit.onCleaveRadius(this, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level <= 0 ? 0D : byLevel(getConfig().cleaveReach, level);
    });
  }

  @Override
  public void unregister() {
    AxesKit.removeCleaveRadius(this);
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().cleaveReach, level), 1), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (!e.startsAirItemUse()) {
      return;
    }
    reach(e.player());
  }

  private void reach(PlayerRef player) {
    if (!ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    BlockRef aimed = player.world().rayTraceBlock(eye.position(), eye.direction().normalize(),
        byLevel(getConfig().reachByLevel, level), false);
    if (aimed == null || !ItemKinds.isLog(aimed.type())) {
      return;
    }
    BlockRef top = AxeFelling.trunkTop(this, aimed, getConfig().columnHeight);
    fire(player, null, top.location(), Mutations.farmed(top), top);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef top = context(BlockRef.class);
    PlayerRef player = use.player();
    if (top == null || !ItemKinds.isLog(top.type()) || !canBlockBreak(player, top.location())) {
      return Outcome.MISSED;
    }
    Id material = top.type();
    if (!ProtectionProbes.attemptBlockBreakProbe(player, top) || !material.equals(top.type())) {
      return Outcome.MISSED;
    }
    ItemRef tool = player.inventory().mainHand();
    List<ItemRef> drops = new ArrayList<>(top.drops(tool, player));
    Loc center = top.center();
    top.setType(AIR, true);
    if (material.equals(top.type())) {
      return Outcome.MISSED;
    }
    for (ItemRef drop : drops) {
      AxeFidelity.flyIn(drop, center, player);
      for (ItemRef left : player.inventory().addItem(drop)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    damageHand(player, 1);
    AxesKit.cue(this, center, AxesDeclarations.CUE_TEAR, FxArgs.builder().id("block", material).build(),
        FxPriority.GAMEPLAY, player, () -> fx(center, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
            .burst(Particles.PORTAL, 12, 0.4D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.2F));
    AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_TEAR, FxArgs.EMPTY, FxPriority.GAMEPLAY,
        player, () -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Right-click a distant log column with an axe and its top log comes off into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to the log in blocks at levels 1, 2 and 3.", impact = "Higher values chop farther trees.")
    double[] reachByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most logs climbed to find the top of a column.", impact = "Higher values reach the tops of taller trees.")
    int columnHeight = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 1_500L, 1_000L};
    }
    @ConfigDoc(value = "Sundering Cleave radius through open space in blocks.", impact = "Higher values extend the arc to more distant enemies.")
    double[] cleaveReach = {5D, 7D, 9D};
  }
}
