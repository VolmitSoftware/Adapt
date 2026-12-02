package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Axes leading Herbalism, third ability: an axe swing harvests the ripe sweet berries, glow berries and cocoa in
 * Cleave's cone and replants them, as Harvest &amp; Replant does. The cone is read from a bounded box.
 */
public final class PollardCut extends PairAbility<PollardCut.Config> {
  private Subscription keys = Subscription.NONE;
  private static final Id BERRY_BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id COCOA = Id.minecraft("cocoa");
  private static final Id CAVE_VINES = Id.minecraft("cave_vines");
  private static final Id CAVE_VINES_PLANT = Id.minecraft("cave_vines_plant");

  public PollardCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  protected void onRuntimeActivated() {
    keys = BindingRoute.on(this, AxesDeclarations.Bindings.POLLARD_CUT, this::swing);
  }

  @Override
  public void unregister() {
    keys.cancel();
    keys = Subscription.NONE;
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().plantsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.LEFT_CLICK_AIR && e.action() != InteractAction.LEFT_CLICK_BLOCK)
        || !BindingRoute.vanilla(e.player(), AxesDeclarations.Bindings.POLLARD_CUT)) {
      return;
    }
    swing(e.player());
  }

  private void swing(PlayerRef player) {
    if (!ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.eyeLocation(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    double radius = cleave == null ? getConfig().radius : cleave.getConfig().radius;
    double cos = Math.cos(Math.toRadians(cleave == null ? getConfig().halfArcDegrees
        : cleave.getHalfArcDegrees(cleave.getActiveLevel(player))));
    int reach = (int) Math.ceil(radius);
    int left = byLevel(getConfig().plantsByLevel, use.level());
    WorldRef world = eye.world();
    int harvested = 0;
    for (int x = -reach; x <= reach && harvested < left; x++) {
      for (int y = -2; y <= 2 && harvested < left; y++) {
        for (int z = -reach; z <= reach && harvested < left; z++) {
          BlockRef block = world.blockAt(eye.blockX() + x, eye.blockY() + y, eye.blockZ() + z);
          Vec3 to = block.center().position().subtract(eye.position());
          double distance = to.length();
          if (distance > radius || distance < 1.0E-4D || look.dot(to.multiply(1D / distance)) < cos) {
            continue;
          }
          if (harvest(player, block)) {
            harvested++;
          }
        }
      }
    }
    if (harvested > 0) {
      AxesKit.cue(this, eye.add(0D, -0.4D, 0D), AxesDeclarations.CUE_POLLARD_SWEEP, AxesKit.arcArgs(player, radius),
          FxPriority.GAMEPLAY, player, () -> {
          });
    }
    return harvested > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean harvest(PlayerRef player, BlockRef block) {
    Id type = block.type();
    BlockStateRef state = block.state();
    if (!(type.equals(BERRY_BUSH) || type.equals(COCOA) || type.equals(CAVE_VINES) || type.equals(CAVE_VINES_PLANT))
        || Mutations.farmedHarvest(block) || !canBlockBreak(player, block.location())) {
      return false;
    }
    if (type.equals(BERRY_BUSH) && state.age() >= 3) {
      block.setState(state.with("age", "1"), true);
      give(player, block, Id.minecraft("sweet_berries"), 2);
      return true;
    }
    if (type.equals(COCOA) && state.age() >= 2) {
      block.setState(state.with("age", "0"), true);
      give(player, block, Id.minecraft("cocoa_beans"), 2);
      return true;
    }
    if ((type.equals(CAVE_VINES) || type.equals(CAVE_VINES_PLANT)) && "true".equals(state.property("berries"))) {
      block.setState(state.with("berries", "false"), true);
      give(player, block, Id.minecraft("glow_berries"), 1);
      return true;
    }
    return false;
  }

  private static void give(PlayerRef player, BlockRef from, Id type, int amount) {
    ItemOps items = AdaptApi.platform().host().items();
    ItemRef fruit = items.create(type, amount);
    AxeFidelity.flyIn(fruit, from.center(), player);
    for (ItemRef left : player.inventory().addItem(fruit)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @ConfigDescription("An axe swing harvests and replants the ripe berries and cocoa in Cleave's cone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most plants harvested per swing at levels 1, 2 and 3.", impact = "Higher values clear more bushes per swing.")
    int[] plantsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Cone reach in blocks without Sundering Cleave.", impact = "Higher values reach farther plants.")
    double radius = 3D;
    @ConfigDoc(value = "Half the cone's width in degrees without Sundering Cleave.", impact = "Higher values sweep wider.")
    double halfArcDegrees = 45D;
  }
}
