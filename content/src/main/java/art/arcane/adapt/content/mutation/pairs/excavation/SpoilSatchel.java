package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingRecipeSources;
import art.arcane.adapt.content.adaptation.crafting.UnmutatedPouch;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBatches;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Excavation leading Crafting, second ability: the soil a shovel digs goes into a satchel instead of the inventory.
 * Placing one of those blocks tops the hotbar stack up from it, and Grading Stakes, Excavation Fuel and recipe-book
 * crafting draw from it. The satchel takes only {@link SpoilStore#TYPES} at every entry; the soil stays in the
 * player's data when the ability is lost, where it can only be withdrawn.
 */
public final class SpoilSatchel extends PairAbility<SpoilSatchel.Config> {
  private static final Set<Id> FILL_SOIL = Set.of(Id.minecraft("dirt"), Id.minecraft("sand"), Id.minecraft("red_sand"),
      Id.minecraft("gravel"));
  private static final int ITEM_ROWS = 2;
  private static final String RECIPE_SOURCE = "excavation-crafting-spoil-satchel";
  private Subscription bound = Subscription.NONE;
  private Subscription stage = Subscription.NONE;
  private Subscription fuel = Subscription.NONE;
  private Subscription recipes = Subscription.NONE;

  public SpoilSatchel(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("bundle"), Id.minecraft("hopper")));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capacityByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    stage = SpoilDrops.stage(SpoilDrops.SATCHEL, this::work);
    ExcavationBatches.onDrops(getId(), (PlayerRef player, List<ItemEntityRef> items) -> {
      if (!items.isEmpty()) {
        SpoilDrops.run(player, items.getFirst().location(), false, items);
      }
    });
    bound = BindingRoute.claim(ExcavationDeclarations.SPADE, getId(), this::opens, this::open);
    Unmaker.yieldWhen(getId(), this::opens);
    fuel = ExcavationFuel.addSource(new ExcavationFuel.SoilSource() {
      @Override
      public int available(PlayerRef p) {
        return getActiveLevel(p) <= 0 ? 0 : fillable(p);
      }

      @Override
      public int take(PlayerRef p, int amount) {
        return getActiveLevel(p) <= 0 ? 0 : draw(p, amount);
      }
    });
    recipes = CraftingRecipeSources.add(RECIPE_SOURCE, (PlayerRef p) -> getActiveLevel(p) > 0 ? new SatchelView(p) : null);
    UnmutatedPouch.page(getId(), SpoilSatchel::listed, (PlayerRef p, ItemRef item) -> SpoilStore.withdraw(p, item.type(),
        item.amount()));
  }

  @Override
  public void unregister() {
    bound.cancel();
    stage.cancel();
    fuel.cancel();
    recipes.cancel();
    ExcavationBatches.stop(getId());
    super.unregister();
  }

  /** Soil of the kinds Grading Stakes and Excavation Fuel use that the satchel holds. */
  private static int fillable(PlayerRef player) {
    int held = 0;
    for (Id type : FILL_SOIL) {
      held += SpoilStore.count(player, type);
    }
    return held;
  }

  private static int draw(PlayerRef player, int amount) {
    int taken = 0;
    for (Id type : FILL_SOIL) {
      if (taken >= amount) {
        break;
      }
      taken += SpoilStore.withdraw(player, type, amount - taken);
    }
    return taken;
  }

  private static List<ItemRef> listed(PlayerRef player) {
    List<ItemRef> listed = new ArrayList<>();
    int[] counts = SpoilStore.counts(player);
    for (int slot = 0; slot < counts.length; slot++) {
      if (counts[slot] > 0) {
        listed.add(AdaptApi.platform().host().items().create(SpoilStore.TYPES.get(slot), counts[slot]));
      }
    }
    return listed;
  }

  // ------------------------------------------------------------------ deposit

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    SpoilDrops.run(e.player(), e.block().center(), Mutations.farmed(e.block()), e.items());
  }

  private void work(PlayerRef player, Loc at, boolean farmed, List<ItemEntityRef> items) {
    if (getActiveLevel(player) <= 0 || ShovelInHand.resolve(player) == null) {
      return;
    }
    for (ItemEntityRef drop : items) {
      if (SpoilStore.accepts(drop.item().type())) {
        fire(player, null, at, farmed, new Batch(items));
        return;
      }
    }
  }

  private record Batch(List<ItemEntityRef> items) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Batch batch = context(Batch.class);
    if (batch == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int capacity = capacity(use.level());
    int stored = 0;
    Id last = null;
    for (ItemEntityRef drop : new ArrayList<>(batch.items())) {
      ItemRef item = drop.item();
      if (!SpoilStore.accepts(item.type())) {
        continue;
      }
      int taken = SpoilStore.deposit(player, item.type(), item.amount(), capacity);
      if (taken <= 0) {
        continue;
      }
      stored += taken;
      last = item.type();
      if (taken >= item.amount()) {
        batch.items().remove(drop);
        drop.remove();
      } else {
        drop.setItem(item.copyWithAmount(item.amount() - taken));
      }
    }
    if (stored <= 0) {
      return Outcome.MISSED;
    }
    Id soil = last;
    Loc hip = player.location().add(0D, 0.9D, 0D);
    Vec3 from = use.at() == null ? Vec3.ZERO : use.at().position().subtract(hip.position());
    HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".counter")
        .with("count", SpoilStore.total(player)).with("capacity", capacity));
    ExcavationFidelity.cue(this, hip, "spoil_satchel", FxArgs.builder().id("block", soil)
            .integer("stored", Math.min(stored, 64)).vector("from", from).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(soil)), 3, 0, 0, 0,
            0.2D, 0.05D).sound(Sounds.ITEM_BUNDLE_INSERT, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  int capacity(int level) {
    return byLevel(getConfig().capacityByLevel, level);
  }

  // ------------------------------------------------------------------- refill

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    Id type = e.itemInHand().type();
    if (getActiveLevel(player) <= 0 || !SpoilStore.accepts(type) || SpoilStore.count(player, type) <= 0) {
      return;
    }
    int slot = player.inventory().heldSlot();
    AdaptApi.scheduler().runEntity(player, () -> refill(player, slot, type), 1L);
  }

  /** Tops the hotbar stack of {@code type} in {@code slot} up to a full stack from the satchel. */
  void refill(PlayerRef player, int slot, Id type) {
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef held = player.inventory().item(slot);
    boolean empty = held == null || held.isEmpty();
    if (!empty && !held.type().equals(type)) {
      return;
    }
    ItemRef template = AdaptApi.platform().host().items().create(type, 1);
    int have = empty ? 0 : held.amount();
    int want = Math.min(template.maxStackSize(), getConfig().refillTo) - have;
    int taken = want <= 0 ? 0 : SpoilStore.withdraw(player, type, want);
    if (taken > 0) {
      player.inventory().setItem(slot, AdaptApi.platform().host().items().create(type, have + taken));
    }
  }

  // --------------------------------------------------------------------- menu

  private boolean opens(PlayerRef player) {
    return player.isOnline() && player.isSneaking() && getActiveLevel(player) > 0
        && ItemKinds.isShovel(player.inventory().mainHand());
  }

  /** The vanilla gesture without the mod, or while the spade key still follows swap hands: sneak and swap hands. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, ExcavationDeclarations.SPADE) || !opens(player)) {
      return;
    }
    open(player);
    e.setCancelled(true);
  }

  void open(PlayerRef player) {
    AdaptApi.platform().menus().open(player, menu(player));
  }

  ChestMenu menu(PlayerRef player) {
    int shown = 0;
    int[] counts = SpoilStore.counts(player);
    MenuSheet sheet = MenuSheet.themed(ITEM_ROWS + 1).layout(MenuLayout.LIST).theme(Id.adapt("crafting"))
        .title(getDisplayName()).closer(ITEM_ROWS, player);
    for (int slot = 0; slot < counts.length; slot++) {
      if (counts[slot] <= 0) {
        continue;
      }
      Id type = SpoilStore.TYPES.get(slot);
      int count = counts[slot];
      sheet.set((shown % MenuSheet.WIDTH) - (MenuSheet.WIDTH / 2), shown / MenuSheet.WIDTH, MenuEntry.of(type)
          .name(TextFormat.WHITE + AdaptApi.platform().host().items().create(type, 1).displayName())
          .lore(TextFormat.GRAY + "x" + count)
          .value(String.valueOf(count))
          .role(MenuRole.ENTRY)
          .on(ClickKind.LEFT, (MenuClick click) -> take(click.viewer(), click.session(), type, 64))
          .on(ClickKind.RIGHT, (MenuClick click) -> take(click.viewer(), click.session(), type, 1)));
      shown++;
    }
    return sheet.build().toBuilder().freePlayerInventory(true)
        .onInventoryShift((MenuSession session, int slot) -> deposit(player, session, slot)).build();
  }

  private void take(PlayerRef player, @Nullable MenuSession session, Id type, int amount) {
    UnmutatedPouch.withdraw(player, getId(), AdaptApi.platform().host().items().create(type, amount));
    refresh(player, session);
  }

  /** A shift-click on a stack in the inventory while the satchel is open: soil goes in, anything else stays put. */
  void deposit(PlayerRef player, @Nullable MenuSession session, int slot) {
    ItemRef stack = player.inventory().item(slot);
    if (getActiveLevel(player) <= 0 || stack == null || stack.isEmpty() || !SpoilStore.accepts(stack.type())) {
      return;
    }
    int taken = SpoilStore.deposit(player, stack.type(), stack.amount(), capacity(getActiveLevel(player)));
    if (taken > 0) {
      player.inventory().setItem(slot, taken >= stack.amount() ? AdaptApi.platform().host().items().empty()
          : stack.copyWithAmount(stack.amount() - taken));
    }
    refresh(player, session);
  }

  private void refresh(PlayerRef player, @Nullable MenuSession session) {
    if (session != null) {
      session.update(menu(player));
    }
  }

  @ConfigDescription("Soil you dig goes into a satchel that refills your building stacks and feeds crafting.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Items the satchel holds at levels 1, 2 and 3.", impact = "Higher values store more spoil before digs drop to the ground.")
    int[] capacityByLevel = {4096, 8192, 16384};
    @ConfigDoc(value = "Size a placed stack is topped back up to from the satchel.", impact = "Lower values keep fewer blocks in the hotbar stack.")
    int refillTo = 64;
  }
}
