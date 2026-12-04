package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/** Crafting leading Trag'oul, third ability: the Compactor presses bones and flesh, and bone blocks yield globes. */
public final class CharnelCompactor extends PairAbility<CharnelCompactor.Config> {
  private static final Id CRAFTING_TABLE = Id.minecraft("crafting_table");
  private static final Id BONE = Id.minecraft("bone");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final Id ROTTEN_FLESH = Id.minecraft("rotten_flesh");
  private static final Id LEATHER = Id.minecraft("leather");
  private final Map<UUID, Integer> pressed = playerState();
  private Subscription compactKey = Subscription.NONE;

  public CharnelCompactor(MutationSlot slot) {
    super(slot, Config.class, BONE_BLOCK);
    requires(CraftingCompactor.ID);
    registerPairItem("kept_globe", () -> Globes.create(false));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().globeChanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    compactKey = BindingRoute.on(this, CraftingDeclarations.BIND_COMPACT, (PlayerRef p) -> compact(p, false));
  }

  @Override
  public void unregister() {
    compactKey.cancel();
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerSwapHandItemsEvent e) {
    if (!BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_COMPACT)) {
      return;
    }
    if (compact(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean compact(PlayerRef player, boolean gesture) {
    if ((gesture && !player.isSneaking()) || player.hasOpenContainer() || getActiveLevel(player) <= 0) {
      return false;
    }
    BlockRef aimed = player.targetBlock(5);
    if (!Parents.learned(player, CraftingCompactor.ID) || aimed == null
        || !CRAFTING_TABLE.equals(aimed.type())) {
      return false;
    }
    fire(player, null, aimed.location(), false);
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef inventory = player.inventory();
    int blocks = press(inventory, BONE, getConfig().bonesPerBlock, BONE_BLOCK);
    int leather = press(inventory, ROTTEN_FLESH, getConfig().fleshPerLeather, LEATHER);
    if (blocks + leather <= 0) {
      return Outcome.MISSED;
    }
    int total = pressed.getOrDefault(player.uuid(), 0) + blocks;
    int globes = 0;
    while (total >= getConfig().blocksPerGlobe) {
      total -= getConfig().blocksPerGlobe;
      if (ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().globeChanceByLevel, use.level())) {
        globes++;
      }
    }
    pressed.put(player.uuid(), total);
    for (int globe = 0; globe < globes; globe++) {
      give(player, Globes.create(false));
    }
    Loc chest = player.location().add(0, 1, 0);
    boolean globed = globes > 0;
    cue(chest, new FxCue(CraftingDeclarations.CUE_COMPACT, FxArgs.builder().integer("blocks", blocks + leather).flag("charnel", true)
            .integer("globes", globes).vector("table", Refunds.bench(player).position().subtract(chest.position())).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.WHITE_ASH, 8, 0, 0.2D, 0, 0.25D, 0.05D)
            .sound(globed ? Sounds.BLOCK_AMETHYST_BLOCK_CHIME : Sounds.BLOCK_BONE_BLOCK_PLACE, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  /** Swaps whole sets of unnamed {@code input} for {@code output}, one per {@code per}; the outputs made. */
  private static int press(InventoryRef inventory, Id input, int per, Id output) {
    int carried = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      if (pressable(inventory.item(slot), input)) {
        carried += inventory.item(slot).amount();
      }
    }
    int made = per <= 0 ? 0 : carried / per;
    if (made <= 0) {
      return 0;
    }
    int left = made * per;
    for (int slot = 0; slot < inventory.size() && left > 0; slot++) {
      ItemRef item = inventory.item(slot);
      if (!pressable(item, input)) {
        continue;
      }
      int take = Math.min(left, item.amount());
      left -= take;
      if (take == item.amount()) {
        inventory.clear(slot);
      } else {
        inventory.setItem(slot, item.copyWithAmount(item.amount() - take));
      }
    }
    for (ItemRef stack : Salvage.stacks(output, made)) {
      inventory.addItem(stack);
    }
    return made;
  }

  private static boolean pressable(ItemRef item, Id input) {
    return item != null && !item.isEmpty() && input.equals(item.type()) && !item.hasDisplayName();
  }

  private static void give(PlayerRef player, ItemRef item) {
    FidelityKit.fly(item, Refunds.bench(player), player);
    List<ItemRef> rest = player.inventory().addItem(item);
    for (ItemRef spill : rest) {
      player.world().dropItem(player.location().position(), spill);
    }
  }

  @ConfigDescription("The Compactor also presses bones into bone blocks and rotten flesh into leather, and bone blocks can make bone globes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bones pressed into one bone block.", impact = "Higher values cost more bones per block; 3 matches the bone meal in a block.")
    int bonesPerBlock = 3;
    @ConfigDoc(value = "Rotten flesh pressed into one leather.", impact = "Higher values cost more flesh per leather.")
    int fleshPerLeather = 2;
    @ConfigDoc(value = "Bone blocks pressed for each globe roll.", impact = "Higher values make globes rarer.")
    int blocksPerGlobe = 9;
    @ConfigDoc(value = "Chance each roll makes a bone globe at levels 1, 2 and 3.", impact = "Higher values make more globes.")
    double[] globeChanceByLevel = {1D / 3D, 0.5D, 1D};
  }
}
