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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Golemancy, third ability: sneak-right-click one of your golems with a Reliquary Portkey to bind it, then
 * use the Portkey anywhere in the golem's world to open its cargo. You take items out; anything you put in comes back.
 */
public final class RemoteCargo extends PairAbility<RemoteCargo.Config> {
  private static final Id CUE = Id.adapt("rift/remote_cargo");

  private static final DataKey<String> PORTKEY_GOLEM = DataKey.adapt("rift_portkey_golem", DataCodecs.STRING);
  private static final DataKey<String> BOUND_GOLEMS = DataKey.adapt("rift_remote_cargo_golems", DataCodecs.STRING);
  private static final int ROW = 9;
  private static final int MAX_SLOTS = 54;

  private final Map<UUID, Long> boundAt = new ConcurrentHashMap<>();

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
    boundAt.put(player.uuid(), AdaptApi.platform().host().currentTick());
    fire(player, golem.entity(), golem.entity().location(), false, new Use(golem, true));
  }

  @ReceiveCancelledEvents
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
    Long bindTick = boundAt.get(player.uuid());
    if (bindTick != null && bindTick == AdaptApi.platform().host().currentTick()) {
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
    List<String> stored = List.copyOf(golem.state().carried());
    List<ItemRef> shown = new ArrayList<>();
    for (String encoded : stored) {
      ItemRef item = decode(encoded);
      if (item != null && shown.size() < MAX_SLOTS) {
        shown.add(item);
      }
    }
    int size = Math.max(ROW, Math.min(MAX_SLOTS, ((shown.size() + ROW - 1) / ROW) * ROW));
    String title = Text.key("adapt.mutated.signature.rift.golemancy.third.title").resolve();
    StorageView view = AdaptApi.platform().menus().openStorage(player, title, size,
        (StorageView closed) -> closed(player, golem, shown, closed));
    if (view == null) {
      return false;
    }
    for (int slot = 0; slot < shown.size(); slot++) {
      view.inventory().setItem(slot, shown.get(slot).copy());
    }
    Fx.cue(this, RiftFidelity.hand(player).add(player.eyeLocation().direction().withY(0D).multiply(0.4D)),
        new FxCue(RiftCues.ACCESS_TEAR, RiftCues.facing(player.eyeLocation().direction())), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter unused) -> {
        });
    MobRef carrier = golem.entity();
    AdaptApi.scheduler().runEntity(carrier, () -> RiftFidelity.tear(this, carrier.location().add(0D, 1.2D, 0D),
        player));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 10, 0D, 0.5D, 0D, 0.4D, 0.05D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.6F, 1.0F));
    return true;
  }

  private void closed(PlayerRef player, GolemHandle golem, List<ItemRef> shown, StorageView view) {
    List<ItemRef> allowance = new ArrayList<>();
    for (ItemRef item : shown) {
      allowance.add(item.copy());
    }
    List<ItemRef> returned = new ArrayList<>();
    for (ItemRef item : view.inventory().contents()) {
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
    List<ItemRef> taken = new ArrayList<>();
    for (ItemRef allowed : allowance) {
      if (allowed.amount() > 0) {
        taken.add(allowed);
      }
    }
    give(player, returned);
    if (taken.isEmpty()) {
      return;
    }
    RiftFidelity.outOfTear(this, player, taken.getFirst().copyWithAmount(1));
    MobRef body = golem.entity();
    if (!AdaptApi.scheduler().runEntity(body, () -> takeFromCargo(player, golem, taken))) {
      clawBack(player, taken);
    }
  }

  private void takeFromCargo(PlayerRef player, GolemHandle golem, List<ItemRef> taken) {
    if (golem.isRetired() || !golem.entity().isValid()) {
      AdaptApi.scheduler().runEntity(player, () -> clawBack(player, taken));
      return;
    }
    List<String> remaining = new ArrayList<>();
    for (String encoded : golem.state().carried()) {
      ItemRef item = decode(encoded);
      if (item == null) {
        remaining.add(encoded);
        continue;
      }
      for (ItemRef owed : taken) {
        if (owed.amount() > 0 && item.amount() > 0 && owed.isSimilar(item)) {
          int moved = Math.min(owed.amount(), item.amount());
          owed.setAmount(owed.amount() - moved);
          item.setAmount(item.amount() - moved);
        }
      }
      if (item.amount() > 0) {
        remaining.add(items().encode(item));
      }
    }
    golem.setCarriedEncoded(remaining);
    List<ItemRef> shortfall = new ArrayList<>();
    for (ItemRef owed : taken) {
      if (owed.amount() > 0) {
        shortfall.add(owed);
      }
    }
    if (!shortfall.isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> clawBack(player, shortfall));
    }
  }

  private static void clawBack(PlayerRef player, List<ItemRef> owed) {
    for (ItemRef item : owed) {
      player.inventory().removeSimilar(item, item.amount());
    }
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

  @ConfigDescription("A Reliquary Portkey binds your golems and opens their cargo from afar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golems you can keep bound at levels 1, 2 and 3; binding another forgets the oldest.", impact = "Higher values let more golems answer your Portkeys.")
    int[] golemsByLevel = {1, 2, 3};
  }
}
