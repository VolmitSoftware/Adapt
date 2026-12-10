package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.content.adaptation.kinetics.KineticsPhalanxReach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Kinetics leading Enchanting, second ability: with a spear held, you use enchanting tables and anvils from farther away. */
public final class LongArmStudy extends PairAbility<LongArmStudy.Config> {
  private static final Id CUE_TOUCH = Id.adapt("kinetics/long_arm");
  private static final Id TABLE = Id.minecraft("enchanting_table");
  private static final Set<String> ANVILS = Set.of("anvil", "chipped_anvil", "damaged_anvil");
  private static final double HAND_REACH = 4.5D;
  private static final String TITLE = "adapt.window.long_arm";

  public LongArmStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lectern"));
    requires(KineticsPhalanxReach.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || !ItemKinds.isSpear(p.inventory().mainHand()) || getActiveLevel(p) <= 0
        || KineticsKit.learned(KineticsPhalanxReach.ID, p) <= 0) {
      return;
    }
    BlockRef station = p.targetBlock(byLevel(getConfig().reachByLevel, getActiveLevel(p)));
    if (station != null && station.center().distance(p.eyeLocation()) > HAND_REACH && (TABLE.equals(station.type())
        || station.type().isMinecraft() && ANVILS.contains(station.type().path())) && checkRegion(p, station.location())) {
      fire(p, null, station.center(), false, station);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef station = context(BlockRef.class);
    PlayerRef p = use.player();
    if (station == null) {
      return Outcome.MISSED;
    }
    Vec3 reach = station.center().position().subtract(p.eyeLocation().position());
    cue(p.eyeLocation(), new FxCue(CUE_TOUCH, KineticsKit.args(this).number("dx", reach.x()).number("dy", reach.y())
        .number("dz", reach.z()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    String title = Text.key(TITLE).resolve(p);
    if (TABLE.equals(station.type())) {
      String kit = getSkillId().path();
      InventoryRef opened = AdaptApi.platform().menus().openContainer(p, station, title, new WindowLook(kit + ":long_arm", kit, TABLE));
      return opened == null ? Outcome.MISSED : Outcome.INSTANT;
    }
    return PortableStations.openWindow(this, p, CraftingStation.ANVIL, title, station) ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("With a spear in your main hand, Phalanx Reach lets you use enchanting tables and anvils from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to the table or anvil at levels 1, 2 and 3, in blocks.", impact = "Higher values work stations from farther away.")
    double[] reachByLevel = {6D, 8D, 10D};
  }
}
