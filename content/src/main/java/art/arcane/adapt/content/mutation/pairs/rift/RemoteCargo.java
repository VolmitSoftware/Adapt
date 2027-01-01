package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.menu.StoreClaims;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rift leading Golemancy, third ability: sneak-right-click one of your golems with a Reliquary Portkey to bind it, then
 * use the Portkey anywhere in the golem's world to open its cargo. Every stack, on every page, leaves the golem while
 * the take-only view is open. What you leave in the view goes back to the golem.
 */
public final class RemoteCargo extends PairAbility<RemoteCargo.Config> {
  private static final Id CUE = Id.adapt("rift/remote_cargo");

  private static final DataKey<String> PORTKEY_GOLEM = DataKey.adapt("rift_portkey_golem", DataCodecs.STRING);
  private static final DataKey<String> BOUND_GOLEMS = DataKey.adapt("rift_remote_cargo_golems", DataCodecs.STRING);
  private static final int ROW = 9;
  private static final int MAX_SLOTS = 54;
  /** Stacks on a page once the cargo outgrows one window; the row under them pages. */
  private static final int PAGE = MAX_SLOTS - ROW;
  private static final int NAV_PREV = PAGE;
  private static final int NAV_INFO = PAGE + 4;
  private static final int NAV_NEXT = MAX_SLOTS - 1;
  private static final String SKIN = "rift:cargo";
  private static final String KIT = "rift";
  /** Take-only cells: a store whose resting rim says nothing goes back in. */
  private static final MenuSkin.Cell TAKE_ONLY = new MenuSkin.Cell(MenuSkin.Role.STORE, MenuSkin.Tone.IDLE, "");
  private static final Id PANE = Id.minecraft("gray_stained_glass_pane");
  private static final Id ARROW = Id.minecraft("arrow");

  private final Map<UUID, Cargo> views = new ConcurrentHashMap<>();

  public RemoteCargo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemsByLevel, level), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !BoundEnderPearl.isBindableItem(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(e.clicked()).orElse(null);
    if (golem == null || golem.isRetired() || !player.uuid().equals(golem.owner())) {
      return;
    }
    e.setCancelled(true);
    if (UseDebounce.mayUse(e)) {
      UseDebounce.bound(e);
      fire(player, golem.entity(), golem.entity().location(), false, new Use(golem, true));
    }
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    PlayerRef player = e.player();
    if ((action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)
        || e.hand() != Hand.MAIN_HAND || e.useItem() == UseResult.DENY || getActiveLevel(player) <= 0) {
      return;
    }
    UUID bound = boundGolem(player.inventory().mainHand());
    if (bound == null) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    if (!UseDebounce.mayUse(e)) {
      return;
    }
    GolemHandle golem = owned(player, bound);
    if (golem == null) {
      failed(player);
      return;
    }
    fire(player, golem.entity(), player.location(), false, new Use(golem, false));
  }

  @Override
  public Outcome run(BlockUse use) {
    Use golemUse = context(Use.class);
    if (golemUse == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean landed = golemUse.bind() ? bind(player, golemUse.golem(), use.level()) : open(player, golemUse.golem());
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean bind(PlayerRef player, GolemHandle golem, int level) {
    ItemRef hand = player.inventory().mainHand();
    if (!BoundEnderPearl.isBindableItem(hand)) {
      return false;
    }
    ItemRef portkey = hand.amount() <= 1 ? hand : BoundEnderPearl.create(new BoundEnderPearl.Data(null));
    BoundEnderPearl.clearBinding(portkey);
    portkey.data().set(PORTKEY_GOLEM, golem.id().toString());
    if (portkey == hand) {
      player.inventory().setMainHand(hand);
    } else {
      hand.setAmount(hand.amount() - 1);
      player.inventory().setMainHand(hand);
      for (ItemRef leftover : player.inventory().addItem(portkey)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
    List<String> golems = boundGolems(player);
    golems.remove(golem.id().toString());
    golems.add(golem.id().toString());
    int keep = Math.max(1, byLevel(getConfig().golemsByLevel, level));
    while (golems.size() > keep) {
      golems.removeFirst();
    }
    player.data().set(BOUND_GOLEMS, String.join(",", golems));
    RiftFidelity.tether(player, "cargo-bind", RiftFidelity.hand(player), golem.entity().location().add(0D, 0.6D, 0D),
        24);
    cue(golem.entity().location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.5F, 0.8F);
          RiftCues.coilRig(this, golem.entity().location(), player, 0.9D, 2.2D);
        });
    return true;
  }

  private boolean open(PlayerRef player, GolemHandle golem) {
    StoreClaims.Claim claim = StoreClaims.claim(player.uuid(), golem.id());
    if (claim == null) {
      return false;
    }
    if (!AdaptApi.scheduler().runEntity(golem.entity(), () -> lift(player, golem, claim), claim::release)) {
      claim.release();
      return false;
    }
    return true;
  }

  /** On the golem's thread: takes every stack out of its cargo, so it cannot deliver one while any page shows it. */
  private void lift(PlayerRef player, GolemHandle golem, StoreClaims.Claim claim) {
    MobRef carrier = golem.entity();
    if (golem.isRetired() || !carrier.isValid()) {
      claim.release();
      return;
    }
    List<String> kept = new ArrayList<>();
    List<ItemRef> lifted = new ArrayList<>();
    for (String encoded : golem.state().carried()) {
      ItemRef item = decode(encoded);
      if (item == null || item.isEmpty()) {
        kept.add(encoded);
      } else {
        lifted.add(item);
      }
    }
    if (lifted.isEmpty()) {
      claim.release();
      AdaptApi.scheduler().runEntity(player, () -> empty(player));
      return;
    }
    golem.setCarriedEncoded(kept);
    Loc origin = carrier.location();
    RiftFidelity.tear(this, origin.add(0D, 1.2D, 0D), player);
    Cargo cargo = new Cargo(player, golem, origin, lifted, claim);
    Runnable unshown = once(() -> {
      claim.release();
      stow(cargo, cargo.remaining());
    });
    if (!AdaptApi.scheduler().runEntity(player, () -> show(cargo, unshown), unshown)) {
      unshown.run();
    }
  }

  private void show(Cargo cargo, Runnable unshown) {
    PlayerRef player = cargo.player;
    int size = cargo.windowSize();
    String title = Text.key("adapt.mutated.signature.rift.golemancy.third.title").resolve();
    StorageView view = AdaptApi.platform().menus().openStorage(player, title, size, cargo.skin(size),
        (StorageView closed) -> closed(cargo, closed));
    if (view == null) {
      unshown.run();
      return;
    }
    cargo.view = view;
    views.put(player.uuid(), cargo);
    cargo.claim.shown(view);
    cargo.render();
    Fx.cue(this, RiftFidelity.hand(player).add(player.eyeLocation().direction().withY(0D).multiply(0.4D)),
        new FxCue(RiftCues.ACCESS_TEAR, RiftCues.facing(player.eyeLocation().direction())), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter unused) -> {
        });
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 10, 0D, 0.5D, 0D, 0.4D, 0.05D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.6F, 1.0F));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    Cargo cargo = currentCargo(e.player());
    int slot = e.rawSlot();
    if (cargo == null || slot < 0) {
      return;
    }
    if (slot >= cargo.view.size()) {
      if (e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
        e.setCancelled(true);
      }
      return;
    }
    if (!cargo.paged() || slot < PAGE) {
      if (placesInCargo(e)) {
        e.setCancelled(true);
      }
      return;
    }

    e.setCancelled(true);
    int next = cargo.page + (slot == NAV_NEXT ? 1 : slot == NAV_PREV ? -1 : 0);
    if (next == cargo.page || next < 0 || next >= cargo.pages()) {
      return;
    }
    give(e.player(), cargo.settle());
    cargo.page = next;
    cargo.render();
    sfx(e.player().location(), Sounds.UI_BUTTON_CLICK, 0.3F, 1.4F, FxKind.AESTHETIC, e.player());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryDragEvent e) {
    Cargo cargo = currentCargo(e.player());
    if (cargo == null) {
      return;
    }
    for (int slot : e.rawSlots()) {
      if (slot >= 0 && slot < cargo.view.size()) {
        e.setCancelled(true);
        return;
      }
    }
  }

  private @Nullable Cargo currentCargo(PlayerRef player) {
    Cargo cargo = views.get(player.uuid());
    return cargo != null && cargo.view == AdaptApi.platform().menus().currentStorage(player) ? cargo : null;
  }

  private static boolean placesInCargo(InventoryClickEvent click) {
    return switch (click.bundleTransfer()) {
      case TO_SLOT -> true;
      case TO_CURSOR -> false;
      case NONE -> placesStackInCargo(click);
    };
  }

  private static boolean placesStackInCargo(InventoryClickEvent click) {
    return switch (click.action()) {
      case PLACE_ALL, PLACE_SOME, PLACE_ONE, SWAP_WITH_CURSOR, UNKNOWN -> true;
      case HOTBAR_SWAP -> switch (click.click()) {
        case NUMBER_KEY -> click.hotbarButton() < 0 || carriesItem(click.player().inventory().item(click.hotbarButton()));
        case SWAP_OFFHAND -> carriesItem(click.player().inventory().offHand());
        default -> true;
      };
      default -> false;
    };
  }

  private static boolean carriesItem(@Nullable ItemRef item) {
    return item != null && !item.isEmpty();
  }

  /** What is left on every page goes back to the golem; anything the player put in goes back to the player. */
  private void closed(Cargo cargo, StorageView view) {
    if (!cargo.claim.active()) {
      return;
    }
    cargo.claim.release();
    views.remove(cargo.player.uuid(), cargo);
    cargo.view = view;
    give(cargo.player, cargo.settle());
    if (!cargo.taken.isEmpty()) {
      RiftFidelity.outOfTear(this, cargo.player, cargo.taken.getFirst().copyWithAmount(1));
    }
    List<ItemRef> back = cargo.remaining();
    if (!back.isEmpty()) {
      stow(cargo, back);
    }
  }

  /** Puts {@code stacks} back into the golem's cargo, or hands them to the player when the golem is gone. */
  private static void stow(Cargo cargo, List<ItemRef> stacks) {
    GolemHandle golem = cargo.golem;
    Runnable handBack = once(() -> handBack(cargo, stacks));
    boolean scheduled = AdaptApi.scheduler().runEntity(golem.entity(), () -> {
      if (golem.isRetired() || !golem.entity().isValid()) {
        handBack.run();
        return;
      }
      List<String> carried = new ArrayList<>(golem.state().carried());
      for (ItemRef stack : stacks) {
        carried.add(items().encode(stack));
      }
      golem.setCarriedEncoded(carried);
    }, handBack);
    if (!scheduled) {
      handBack.run();
    }
  }

  private static void handBack(Cargo cargo, List<ItemRef> stacks) {
    PlayerRef player = cargo.player;
    Runnable spill = once(() -> spill(cargo.origin, stacks));
    if (!AdaptApi.scheduler().runEntity(player, () -> give(player, stacks), spill)) {
      spill.run();
    }
  }

  private static void spill(Loc at, List<ItemRef> stacks) {
    boolean scheduled = AdaptApi.scheduler().runAt(at, () -> {
      for (ItemRef stack : stacks) {
        at.world().dropItemNaturally(at.position(), stack);
      }
    });
    if (!scheduled) {
      AdaptApi.log().warn("Remote Cargo could not return " + stacks.size() + " stacks at " + at + ".");
    }
  }

  private static Runnable once(Runnable task) {
    AtomicBoolean ran = new AtomicBoolean();
    return () -> {
      if (ran.compareAndSet(false, true)) {
        task.run();
      }
    };
  }

  private static void give(PlayerRef player, List<ItemRef> stacks) {
    for (ItemRef stack : stacks) {
      for (ItemRef leftover : player.inventory().addItem(stack)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
  }

  private @Nullable GolemHandle owned(PlayerRef player, UUID golemId) {
    if (!boundGolems(player).contains(golemId.toString())) {
      return null;
    }
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null) {
      return null;
    }
    for (GolemHandle handle : registry.loadedOf(player.uuid())) {
      MobRef body = handle.entity();
      if (handle.id().equals(golemId) && !handle.isRetired() && body != null && body.isValid()
          && body.location().sameWorld(player.location())) {
        return handle;
      }
    }
    return null;
  }

  /** An empty cargo opens no window: the Portkey fizzles and says so, and the next use is free to open. */
  private void empty(PlayerRef player) {
    failed(player);
    HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.mutated.signature.rift.golemancy.third.empty").resolve());
  }

  private void failed(PlayerRef player) {
    cue(player.eyeLocation(), RiftCues.fizzleAtEye(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 3, 0.2D)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 1F, 0.8F));
  }

  private static @Nullable UUID boundGolem(ItemRef item) {
    if (item == null || !BoundEnderPearl.isBindableItem(item)) {
      return null;
    }
    String raw = item.data().get(PORTKEY_GOLEM);
    try {
      return raw == null ? null : UUID.fromString(raw);
    } catch (IllegalArgumentException corrupt) {
      return null;
    }
  }

  private static List<String> boundGolems(PlayerRef player) {
    String raw = player.data().get(BOUND_GOLEMS);
    List<String> golems = new ArrayList<>();
    if (raw != null) {
      for (String id : raw.split(",")) {
        if (!id.isBlank()) {
          golems.add(id);
        }
      }
    }
    return golems;
  }

  private static @Nullable ItemRef decode(String encoded) {
    try {
      return items().decode(encoded);
    } catch (RuntimeException corrupt) {
      return null;
    }
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private record Use(GolemHandle golem, boolean bind) {
  }

  /**
   * One open cargo window over stacks lifted out of the golem. The stacks are split into pages of {@link #PAGE} once
   * they outgrow one window; each page keeps what is still on it. A page is settled when it is turned away from or the
   * window closes: what is missing was taken, anything extra goes back to the player, and on close what every page
   * still holds goes back to the golem.
   */
  private static final class Cargo {
    private final PlayerRef player;
    private final GolemHandle golem;
    private final Loc origin;
    private final int stacks;
    private final List<List<ItemRef>> pages = new ArrayList<>();
    private final List<ItemRef> taken = new ArrayList<>();
    private final StoreClaims.Claim claim;
    private int page;
    private StorageView view;

    private Cargo(PlayerRef player, GolemHandle golem, Loc origin, List<ItemRef> stacks, StoreClaims.Claim claim) {
      this.player = player;
      this.claim = claim;
      this.golem = golem;
      this.origin = origin;
      this.stacks = stacks.size();
      int perPage = stacks.size() > MAX_SLOTS ? PAGE : MAX_SLOTS;
      for (int start = 0; start < stacks.size() || start == 0; start += perPage) {
        pages.add(new ArrayList<>(stacks.subList(start, Math.min(stacks.size(), start + perPage))));
      }
    }

    boolean paged() {
      return pages.size() > 1;
    }

    int pages() {
      return pages.size();
    }

    int windowSize() {
      return paged() ? MAX_SLOTS : Math.max(ROW, ((stacks + ROW - 1) / ROW) * ROW);
    }

    /** What every page still holds. */
    List<ItemRef> remaining() {
      List<ItemRef> left = new ArrayList<>();
      for (List<ItemRef> shown : pages) {
        left.addAll(shown);
      }
      return left;
    }

    /** Every cargo cell take-only; a paged window adds its nav row, an arrow a button only where it turns a page. */
    MenuSkin skin(int size) {
      if (size == ROW) {
        MenuSkin.Builder skin = MenuSkin.builder(SKIN, KIT).panel(0, 0, MenuSkin.DISPENSER_SIDE, MenuSkin.DISPENSER_SIDE, "");
        for (int slot = 0; slot < ROW; slot++) {
          skin.cell(slot, TAKE_ONLY);
        }
        return skin.build();
      }
      int cells = paged() ? PAGE : size;
      MenuSkin.Builder skin = MenuSkin.builder(SKIN, KIT).panel(0, 0, ChestMenu.COLUMNS, cells / ROW, "");
      for (int slot = 0; slot < cells; slot++) {
        skin.cell(slot, TAKE_ONLY);
      }
      if (paged()) {
        for (int slot = PAGE; slot < MAX_SLOTS; slot++) {
          skin.cell(slot, MenuSkin.Cell.of(MenuSkin.Role.NONE));
        }
        skin.cell(NAV_INFO, MenuSkin.Cell.of(MenuSkin.Role.SHOW));
        if (page > 0) {
          skin.cell(NAV_PREV, MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
        }
        if (page < pages.size() - 1) {
          skin.cell(NAV_NEXT, MenuSkin.Cell.of(MenuSkin.Role.BUTTON));
        }
      }
      return skin.build();
    }

    void render() {
      List<ItemRef> shown = pages.get(page);
      int cells = paged() ? PAGE : view.size();
      for (int slot = 0; slot < cells; slot++) {
        if (slot < shown.size()) {
          view.inventory().setItem(slot, shown.get(slot).copy());
        } else {
          view.inventory().clear(slot);
        }
      }
      if (!paged()) {
        return;
      }
      for (int slot = PAGE; slot < MAX_SLOTS; slot++) {
        view.inventory().setItem(slot, nav(PANE, " "));
      }
      view.inventory().setItem(NAV_INFO, nav(PANE, TextFormat.GRAY + Text.key("adapt.crafting.backpacks.page")
          .withMarkup("page", String.valueOf(page + 1)).withMarkup("pages", String.valueOf(pages.size())).resolve()));
      if (page > 0) {
        view.inventory().setItem(NAV_PREV, nav(ARROW, TextFormat.YELLOW + Text.key("adapt.crafting.backpacks.prev_page").resolve()));
      }
      if (page < pages.size() - 1) {
        view.inventory().setItem(NAV_NEXT, nav(ARROW, TextFormat.YELLOW + Text.key("adapt.crafting.backpacks.next_page").resolve()));
      }
      view.reskin(skin(MAX_SLOTS));
    }

    /**
     * Settles the shown page against its cells: what is gone is added to {@link #taken}, the page keeps what is left,
     * and what was put in is returned to be handed back.
     */
    List<ItemRef> settle() {
      List<ItemRef> allowance = new ArrayList<>();
      for (ItemRef item : pages.get(page)) {
        allowance.add(item.copy());
      }
      List<ItemRef> returned = new ArrayList<>();
      int cells = paged() ? PAGE : view.size();
      for (int slot = 0; slot < cells; slot++) {
        ItemRef item = view.inventory().item(slot);
        if (item == null || item.isEmpty()) {
          continue;
        }
        int left = item.amount();
        for (ItemRef allowed : allowance) {
          if (left <= 0) {
            break;
          }
          if (allowed.amount() > 0 && allowed.isSimilar(item)) {
            int kept = Math.min(left, allowed.amount());
            allowed.setAmount(allowed.amount() - kept);
            left -= kept;
          }
        }
        if (left > 0) {
          returned.add(item.copyWithAmount(left));
        }
      }
      List<ItemRef> kept = new ArrayList<>();
      for (int index = 0; index < allowance.size(); index++) {
        ItemRef owed = allowance.get(index);
        ItemRef had = pages.get(page).get(index);
        if (owed.amount() > 0) {
          taken.add(owed);
        }
        if (had.amount() > owed.amount()) {
          kept.add(had.copyWithAmount(had.amount() - owed.amount()));
        }
      }
      pages.set(page, kept);
      return returned;
    }

    private static ItemRef nav(Id type, String name) {
      ItemRef item = items().create(type, 1);
      item.setDisplayName(name);
      return item;
    }
  }

  @ConfigDescription("A Reliquary Portkey binds your golems and opens their cargo from afar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golems you can keep bound at levels 1, 2 and 3; binding another forgets the oldest.", impact = "Higher values let more golems answer your Portkeys.")
    int[] golemsByLevel = {2, 3, 5};
  }
}
