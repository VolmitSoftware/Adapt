package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Crafting leading Excavation, second ability: sneak and swap hands with a shovel to raise a rampart of packed earth
 * two blocks ahead, row by row, from the dirt and mud you carry, one item per block.
 */
public final class Earthwork extends PairAbility<Earthwork.Config> {
  private static final Id COARSE_DIRT = Id.minecraft("coarse_dirt");
  private static final Id PACKED_MUD = Id.minecraft("packed_mud");
  /** The main inventory and hotbar, where CarriedSupply looks before the Backpacks. */
  private static final int STORAGE_SLOTS = 36;
  private Subscription key = Subscription.NONE;

  public Earthwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("packed_mud"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + "x" + getConfig().height, 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    Unmaker.yieldWhen(getId(), this::claims);
    key = BindingRoute.claim(CraftingDeclarations.BIND_COMPACT, getId(), this::claims, this::raise);
  }

  @Override
  public void unregister() {
    Unmaker.yieldWhen(getId(), (PlayerRef player) -> false);
    key.cancel();
    super.unregister();
  }

  /** Sneak and swap hands with a shovel in the main hand; without a shovel the gesture stays the Compactor's. */
  private boolean claims(PlayerRef player) {
    return player.isOnline() && player.isSneaking() && !player.hasOpenContainer()
        && ItemKinds.isShovel(player.inventory().mainHand()) && getActiveLevel(player) > 0;
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, CraftingDeclarations.BIND_COMPACT) || !claims(player)) {
      return;
    }
    e.setCancelled(true);
    raise(player);
  }

  private void raise(PlayerRef player) {
    if (readyToFire(player)) {
      fire(player, null, player.location(), false, new Raise());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(Raise.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    Loc feet = player.location();
    Vec3 look = feet.direction();
    boolean alongX = Math.abs(look.z()) >= Math.abs(look.x());
    int forwardX = alongX ? 0 : (look.x() >= 0 ? 1 : -1);
    int forwardZ = alongX ? (look.z() >= 0 ? 1 : -1) : 0;
    int width = byLevel(c.widthByLevel, use.level());
    int half = width / 2;
    BlockRef center = feet.world().blockAt(feet.blockX(), feet.blockY(), feet.blockZ())
        .relative(forwardX * c.distance, 0, forwardZ * c.distance);
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int row = 0; row < c.height; row++) {
      rows.add(new ArrayList<>());
    }
    for (int i = -half; i <= half; i++) {
      BlockRef base = ground(center.relative(alongX ? i : 0, 0, alongX ? 0 : i));
      if (base == null || occupied(base, c.height)) {
        continue;
      }
      for (int row = 0; row < c.height; row++) {
        BlockRef cell = base.relative(0, row, 0);
        if (open(cell) && canBlockPlace(player, cell.location())
            && ProtectionProbes.attemptBlockPlaceProbe(player, cell)) {
          rows.get(row).add(cell);
        }
      }
    }
    int dirt = carried(player, this::dirt);
    int mud = carried(player, this::mud);
    BuildBatch.Builder batch = BuildBatch.of(this, player).payFrom(new Supply(player));
    int planned = 0;
    for (List<BlockRef> row : rows) {
      for (BlockRef cell : row) {
        if (dirt > 0) {
          batch.place(cell, AdaptApi.platform().host().items().blockState(COARSE_DIRT), item(COARSE_DIRT));
          dirt--;
        } else if (mud > 0) {
          batch.place(cell, AdaptApi.platform().host().items().blockState(PACKED_MUD), item(PACKED_MUD));
          mud--;
        } else {
          break;
        }
        planned++;
      }
    }
    if (planned == 0) {
      return Outcome.MISSED;
    }
    int riseTicks = Math.max(1, c.riseTicks);
    if (!BuildBatches.start(batch.pace(Math.max(1, (int) Math.ceil(planned / (double) riseTicks))).build())) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc wall = center.location().add(0.5D, 0D, 0.5D);
    Vec3 along = new Vec3(alongX ? 1 : 0, 0, alongX ? 0 : 1);
    BlockStateRef soil = AdaptApi.platform().host().items().blockState(COARSE_DIRT);
    cue(wall, new FxCue(CraftingPairCues.EARTHWORK, FxArgs.builder().vector("along", along).integer("width", width)
            .integer("height", c.height).integer("rise", riseTicks).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(soil), c.fallbackDustPerColumn * width, along.x() * half, 0.6D,
                along.z() * half, 0.1D, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 1F, 0.8F));
    return Outcome.QUIET;
  }

  /** The column's base: the block at foot height, one up when that is solid, or down to the ground below a drop. */
  private @Nullable BlockRef ground(BlockRef start) {
    BlockRef base = start;
    if (!open(base)) {
      base = base.relative(0, 1, 0);
      return open(base) ? base : null;
    }
    for (int step = 0; step < getConfig().maxDrop && open(base.relative(0, -1, 0)); step++) {
      base = base.relative(0, -1, 0);
    }
    return base;
  }

  private static boolean open(BlockRef block) {
    return (block.isAir() || block.isReplaceable()) && !block.isLiquid();
  }

  /** A player standing anywhere in the column keeps it open; the rampart never closes over someone. */
  private static boolean occupied(BlockRef base, int height) {
    Box column = new Box(base.x(), base.y(), base.z(), base.x() + 1D, base.y() + height, base.z() + 1D);
    return !base.world().entitiesIn(column, (EntityRef entity) -> entity instanceof PlayerRef).isEmpty();
  }

  private boolean dirt(ItemRef item) {
    return item.type().isMinecraft() && getConfig().dirtItems.contains(item.type().path());
  }

  private boolean mud(ItemRef item) {
    return item.type().isMinecraft() && getConfig().mudItems.contains(item.type().path());
  }

  /** Matching items in the inventory's storage slots and the closed Backpacks carried, as CarriedSupply takes them. */
  private static int carried(PlayerRef player, Predicate<ItemRef> match) {
    int count = 0;
    InventoryRef inventory = player.inventory();
    for (int slot = 0; slot < Math.min(STORAGE_SLOTS, inventory.size()); slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack != null && !stack.isEmpty() && !BackpackItem.isBackpack(stack) && match.test(stack)) {
        count += stack.amount();
      }
    }
    for (InventoryRef pack : CraftingBackpacks.carried(player)) {
      for (ItemRef stack : pack.contents()) {
        if (stack != null && !stack.isEmpty() && match.test(stack)) {
          count += stack.amount();
        }
      }
    }
    return count;
  }

  private static ItemRef item(Id type) {
    return AdaptApi.platform().host().items().create(type, 1);
  }

  /** Pays coarse dirt cells from carried dirt and packed mud cells from carried mud, inventory first. */
  private final class Supply implements BuildPayment {
    private final PlayerRef player;

    private Supply(PlayerRef player) {
      this.player = player;
    }

    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      Predicate<ItemRef> match = PACKED_MUD.equals(unit.type()) ? Earthwork.this::mud : Earthwork.this::dirt;
      ItemRef found = CarriedSupply.find(player, match);
      if (found == null || CarriedSupply.take(player, (ItemRef stack) -> stack.isSimilar(found), 1) < 1) {
        return null;
      }
      return found.copyWithAmount(1);
    }

    @Override
    public void giveBack(ItemRef taken) {
      BuildPayment.give(player, List.of(taken));
    }
  }

  private record Raise() {
  }

  @ConfigDescription("Sneak and swap hands with a shovel to raise a rampart of packed earth from the dirt and mud you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rampart width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more of the field.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Rampart height in blocks.", impact = "Higher values hide taller attackers and cost more earth.")
    int height = 3;
    @ConfigDoc(value = "Blocks between you and the rampart.", impact = "Higher values raise it further ahead.")
    int distance = 2;
    @ConfigDoc(value = "Ticks the rampart takes to rise, bottom row first.", impact = "Lower values raise it faster.")
    int riseTicks = 10;
    @ConfigDoc(value = "Blocks a column may step down to reach the ground over a dip.", impact = "Higher values follow deeper dips.")
    int maxDrop = 2;
    @ConfigDoc(value = "Item ids, without the minecraft prefix, laid as coarse dirt.", impact = "Adding ids lets more earth build the rampart.")
    List<String> dirtItems = new ArrayList<>(List.of("dirt", "coarse_dirt", "rooted_dirt", "grass_block", "podzol",
        "mycelium", "dirt_path"));
    @ConfigDoc(value = "Item ids, without the minecraft prefix, laid as packed mud.", impact = "Adding ids lets more mud build the rampart.")
    List<String> mudItems = new ArrayList<>(List.of("mud", "packed_mud", "muddy_mangrove_roots"));
    @ConfigDoc(value = "Dust bits per column a plain viewer sees as the rampart rises.", impact = "Higher values show a thicker plume.")
    int fallbackDustPerColumn = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
