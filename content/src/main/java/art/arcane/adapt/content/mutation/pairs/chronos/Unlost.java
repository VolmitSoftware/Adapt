package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ItemDespawnEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Crafting, second ability: gear the player crafted is remembered when its dropped item is destroyed
 * for good (lava, fire, the void, an explosion, cactus or despawning), and can be recalled to the hand from a clock
 * menu for stored bottle time. Entries for an owner who is offline wait in memory until they join.
 */
public final class Unlost extends PairAbility<Unlost.Config> {
  public static final Id CUE = Id.adapt("chronos/unlost");
  private static final Id CLOCK = Id.minecraft("clock");
  private static final int LIST_BYTES = 96 * 1024;
  private static final char SEPARATOR = ';';

  private final MutationStore.PlayerSlot<List<String>> lost = MutationStore.player(this, "lost", DataCodecs.STRING_LIST,
      LIST_BYTES);
  private final Map<UUID, List<String>> waiting = new ConcurrentHashMap<>();

  public Unlost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.valueOf(byLevel(getConfig().keptByLevel, level)), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  public void unregister() {
    waiting.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemDespawnEvent e) {
    if (!e.isCancelled()) {
      remember(e.item());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if ((e.cause() == EntityRemoveEvent.Cause.DESTROYED || e.cause() == EntityRemoveEvent.Cause.OUT_OF_WORLD)
        && e.entity() instanceof ItemEntityRef item) {
      remember(item);
    }
  }

  private void remember(ItemEntityRef entity) {
    ItemRef stack = entity.item();
    UUID owner = Forging.crafter(stack);
    if (owner == null || Heirloom.kind(stack) == Heirloom.Kind.NONE || BorrowedMakings.bound(stack)) {
      return;
    }
    String entry = encode(stack);
    if (entry == null) {
      return;
    }
    PlayerRef online = AdaptApi.platform().host().player(owner);
    if (online == null) {
      waiting.computeIfAbsent(owner, (UUID unused) -> new ArrayList<>()).add(entry);
      return;
    }
    AdaptApi.scheduler().runEntity(online, () -> add(online, List.of(entry)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    List<String> queued = waiting.remove(e.player().uuid());
    if (queued != null) {
      add(e.player(), queued);
    }
  }

  /** Adds entries to the player's list, newest last, dropping the oldest past the level's cap. */
  private void add(PlayerRef player, List<String> entries) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    List<String> kept = new ArrayList<>(lost.getOr(player, List::of));
    kept.addAll(entries);
    int cap = Math.max(1, byLevel(getConfig().keptByLevel, level));
    while (kept.size() > cap) {
      kept.removeFirst();
    }
    while (!kept.isEmpty() && !lost.set(player, kept)) {
      kept.removeFirst();
    }
  }

  /** The items the player can recall, oldest first. */
  List<ItemRef> remembered(PlayerRef player) {
    List<ItemRef> items = new ArrayList<>();
    for (String entry : lost.getOr(player, List::of)) {
      ItemRef item = decode(entry);
      if (item != null) {
        items.add(item);
      }
    }
    return items;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_AIR || !player.isSneaking()
        || !CLOCK.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0 || !UseDebounce.mayUse(e)) {
      return;
    }
    open(player);
  }

  private void open(PlayerRef player) {
    List<ItemRef> items = remembered(player);
    MenuSheet window = MenuSheet.plain(1);
    window.layout(MenuLayout.LIST).theme(Id.adapt("chronos"));
    window.title(message("lost").resolve(player));
    int shown = Math.min(items.size(), MenuSheet.WIDTH);
    for (int index = 0; index < shown; index++) {
      int chosen = items.size() - 1 - index;
      ItemRef item = items.get(chosen);
      window.set(MenuSheet.centeredPosition(index, shown), 0, MenuEntry.of(item.type())
          .name(TextFormat.WHITE + item.displayName())
          .lore(TextFormat.GRAY + message("recall").resolve(player))
          .role(MenuRole.ENTRY)
          .on(ClickKind.LEFT, (MenuClick click) -> {
            MenuSheet.close(click);
            recall(player, chosen);
          }));
    }
    AdaptApi.platform().menus().open(player, window.build());
  }

  /** Recalls entry {@code index} of the list for stored time, when the cooldown allows. */
  boolean recall(PlayerRef player, int index) {
    return fire(player, null, player.location(), false, index);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Integer index = context(Integer.class);
    List<String> entries = new ArrayList<>(lost.getOr(player, List::of));
    if (index == null || index < 0 || index >= entries.size()) {
      return Outcome.MISSED;
    }
    ItemRef item = decode(entries.get(index));
    if (item == null) {
      entries.remove((int) index);
      lost.set(player, entries.isEmpty() ? null : entries);
      return Outcome.MISSED;
    }
    double cost = byLevel(getConfig().costSecondsByLevel, use.level());
    if (!ChronoTimeBottle.spendCarried(player, cost)) {
      return Outcome.MISSED;
    }
    entries.remove((int) index);
    lost.set(player, entries.isEmpty() ? null : entries);
    if (player.inventory().mainHand().isEmpty()) {
      player.inventory().setMainHand(item);
    } else {
      for (ItemRef left : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "chronos.unlost.recalls", 1);
    show(player);
    return Outcome.QUIET;
  }

  /** The recalled item forms in the hand out of amber motes spiralling in backward. */
  private void show(PlayerRef player) {
    Loc at = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(at, new FxCue(CUE, FxArgs.builder().number("radius", 0.6D).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> cueFx
            .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), 8, 0D, 0.1D, 0D, 0.3D, 0D)
            .particle(Particles.dust(SkillMaterial.CRAFTING_WARM_IRON, 0.5F), 3, 0D, 0.05D, 0D, 0.1D, 0D)
            .sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5F, 1.4F));
    ChronosCues.packCard(this, at, player, PackLook.HOUR_DIAL, SkillMaterial.CHRONOS_SAND, 0.3D, Quat.IDENTITY, 12);
  }

  private static @Nullable String encode(ItemRef stack) {
    try {
      return AdaptApi.clock().millis() + String.valueOf(SEPARATOR)
          + Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serialize(stack));
    } catch (RuntimeException failed) {
      return null;
    }
  }

  private static @Nullable ItemRef decode(String entry) {
    int split = entry.indexOf(SEPARATOR);
    try {
      ItemRef item = AdaptApi.platform().host().items().deserialize(Base64.getDecoder().decode(entry.substring(split + 1)));
      return item == null || item.isEmpty() ? null : item;
    } catch (RuntimeException unreadable) {
      return null;
    }
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  @ConfigDescription("Gear you crafted that is destroyed on the ground is remembered and can be recalled to your hand with a clock for stored time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lost items remembered at levels 1, 2 and 3; the newest are kept.", impact = "Higher values remember more losses.")
    int[] keptByLevel = {3, 5, 8};
    @ConfigDoc(value = "Stored bottle seconds one recall costs at levels 1, 2 and 3.", impact = "Lower values make recalls cheaper.")
    double[] costSecondsByLevel = {120D, 90D, 60D};

    public Config() {
      cooldownMillisByLevel = new long[]{600_000L, 420_000L, 300_000L};
    }
  }
}
