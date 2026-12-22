package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Chronos, second ability: food, crossbows and shields you crafted are quicker in your hands. A
 * hurried eat or crossbow load is a shorter remaining use set when the use starts; a hit during it puts the rest back
 * at vanilla speed. The shield's zero raise delay is a blocks_attacks stamp that lives only while it is raised.
 */
public final class PracticedHands extends PairAbility<PracticedHands.Config> {
  static final Id CROSSBOW = Id.minecraft("crossbow");
  static final Id SHIELD = Id.minecraft("shield");
  private static final Id QUICK_CHARGE = Id.minecraft("quick_charge");
  private final Map<UUID, Hurry> hurries = playerState();
  private final Map<UUID, ItemRef> raised = playerState();

  public PracticedHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_apple"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().eatShareByLevel, level), 0), 1);
    statLore(v, Format.pc(1D - byLevel(getConfig().crossbowShareByLevel, level), 0), 2);
    statLore(v, onOff(level >= getConfig().instantShieldFromLevel), 3);
  }

  @Override
  public void unregister() {
    for (UUID player : List.copyOf(raised.keySet())) {
      lower(player);
    }
    super.unregister();
  }

  /** Food, crossbows and shields this crafter makes carry their crafter mark. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && kind(result) != null && Forging.crafter(result) == null && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      Forging.stamp(marked, e.player());
      e.setResult(marked);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (!e.startsItemUse()) {
      return;
    }
    PlayerRef player = e.player();
    Hand hand = e.hand() == null ? Hand.MAIN_HAND : e.hand();
    ItemRef item = player.inventory().hand(hand);
    Kind kind = kind(item);
    if (kind == null || !Forging.craftedBy(item, player) || getActiveLevel(player) <= 0
        || kind == Kind.CROSSBOW && !ItemComponentPort.current().chargedProjectiles(item).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, new Use(kind, hand, item));
  }

  @Override
  public Outcome run(BlockUse use) {
    Use start = context(Use.class);
    if (start == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Config c = getConfig();
    return switch (start.kind()) {
      case FOOD -> {
        int vanilla = eatTicks(start.item().type());
        int hurried = Math.max(c.minEatTicks, (int) Math.round(vanilla * byLevel(c.eatShareByLevel, level)));
        yield hurried >= vanilla ? Outcome.MISSED : hurry(player, start, vanilla, hurried, vanilla, hurried);
      }
      case CROSSBOW -> {
        int charge = Math.max(1, c.crossbowChargeTicks
            - c.quickChargeTicksPerLevel * start.item().enchantmentLevel(QUICK_CHARGE));
        int hurried = Math.max(1, (int) Math.round(charge * byLevel(c.crossbowShareByLevel, level)));
        int duration = charge + c.crossbowReleaseTicks;
        yield hurried >= charge ? Outcome.MISSED
            : hurry(player, start, charge, hurried, duration, duration - (charge - hurried));
      }
      case SHIELD -> level < c.instantShieldFromLevel ? Outcome.MISSED : raise(player, start);
    };
  }

  /** A hit during a hurried eat or load puts the rest of it back at vanilla speed. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D) {
      return;
    }
    Hurry hurry = hurries.remove(player.uuid());
    if (hurry == null) {
      return;
    }
    long elapsed = AdaptApi.clock().tick() - hurry.startTick();
    if (elapsed >= hurry.hurried()) {
      return;
    }
    double done = (double) elapsed / hurry.hurried();
    UseTimePort.current().setUseRemaining(player,
        Math.max(1, hurry.duration() - (int) Math.round(done * hurry.vanilla())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    hurries.remove(e.player().uuid());
    lower(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    hurries.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    lower(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    lower(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    lower(e.player().uuid());
    ItemRef dropped = e.itemDrop().item();
    if (dropped != null && SHIELD.equals(dropped.type())) {
      ItemComponentPort.current().blocksAttacks(dropped, null);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hurries.remove(e.player().uuid());
    lower(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    hurries.remove(e.player().uuid());
    lower(e.player().uuid());
  }

  /** What this ability speeds up about {@code item}, or null when it does not. */
  @Nullable Kind kind(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || getConfig().excludedItems.contains(item.type().toString())) {
      return null;
    }
    if (CROSSBOW.equals(item.type())) {
      return Kind.CROSSBOW;
    }
    if (SHIELD.equals(item.type())) {
      return Kind.SHIELD;
    }
    return AdaptApi.platform().host().items().isEdible(item.type()) ? Kind.FOOD : null;
  }

  /** Vanilla ticks to eat {@code food}. */
  int eatTicks(Id food) {
    Config c = getConfig();
    if (c.quickEatItems.contains(food.toString())) {
      return c.quickEatTicks;
    }
    return c.slowEatItems.contains(food.toString()) ? c.slowEatTicks : c.eatTicks;
  }

  private Outcome hurry(PlayerRef player, Use start, int vanilla, int hurried, int duration, int remaining) {
    hurries.put(player.uuid(), new Hurry(AdaptApi.clock().tick(), vanilla, hurried, duration));
    if (!UseTimePort.current().setUseRemaining(player, remaining)) {
      // The platform sets the active item after the click, so the first try can come a tick early.
      AdaptApi.scheduler().runEntity(player, () -> UseTimePort.current().setUseRemaining(player,
          Math.max(1, remaining - 1)), 1L);
    }
    sendCue(player, start, hurried);
    return Outcome.QUIET;
  }

  private Outcome raise(PlayerRef player, Use start) {
    ItemComponentPort.BlocksAttacksSpec vanilla = ItemComponentPort.BlocksAttacksSpec.SHIELD;
    ItemComponentPort.BlocksAttacksSpec instant = new ItemComponentPort.BlocksAttacksSpec(0F,
        vanilla.disableCooldownScale(), vanilla.damageFactor(), vanilla.horizontalAngle());
    lower(player.uuid());
    if (!ItemComponentPort.current().blocksAttacks(start.item(), instant)) {
      return Outcome.MISSED;
    }
    raised.put(player.uuid(), start.item());
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isBlocking() && !SHIELD.equals(player.activeItem().type())) {
        lower(player.uuid());
      }
    }, getConfig().raiseCheckTicks);
    sendCue(player, start, getConfig().raiseCheckTicks);
    return Outcome.QUIET;
  }

  /** Takes the zero-delay stamp off the shield {@code player} raised, giving it the shield's own value back. */
  private void lower(UUID player) {
    ItemRef shield = raised.remove(player);
    if (shield != null) {
      ItemComponentPort.current().blocksAttacks(shield, null);
    }
  }

  private void sendCue(PlayerRef player, Use start, int ticks) {
    Vec3 hand = FxAnchors.handOffset(player, start.hand());
    cue(player, new FxCue(CraftingPairCues.PRACTICED_HANDS, FxArgs.builder().text("kind", start.kind().cue())
            .flag("off_hand", start.hand() == Hand.OFF_HAND).integer("ticks", ticks).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.END_ROD, 2, hand.x(), hand.y(), hand.z(), 0.12D, 0.005D));
  }

  enum Kind {
    FOOD("eat"), CROSSBOW("load"), SHIELD("block");

    private final String cue;

    Kind(String cue) {
      this.cue = cue;
    }

    String cue() {
      return cue;
    }
  }

  private record Use(Kind kind, Hand hand, ItemRef item) {
  }

  /** One hurried use: when it started, its vanilla length, its hurried length and the use's full remaining at start. */
  private record Hurry(long startTick, int vanilla, int hurried, int duration) {
  }

  @ConfigDescription("Food, crossbows and shields you crafted are quicker in your hands; a hit mid-use slows the rest back to vanilla.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the normal eating time your crafted food takes at levels 1, 2 and 3.", impact = "Lower values eat faster.")
    double[] eatShareByLevel = {0.6D, 0.5D, 0.4D};
    @ConfigDoc(value = "Fewest ticks a hurried eat can take.", impact = "Lower values allow faster eating.")
    int minEatTicks = 12;
    @ConfigDoc(value = "Share of the normal charge time your crafted crossbows take at levels 1, 2 and 3.", impact = "Lower values load faster.")
    double[] crossbowShareByLevel = {0.8D, 0.7D, 0.6D};
    @ConfigDoc(value = "Level from which shields you crafted block from the first tick of raising.", impact = "Lower values unlock the instant shield sooner.")
    int instantShieldFromLevel = 2;
    @ConfigDoc(value = "Vanilla ticks to eat most food.", impact = "Match the game's eating time.")
    int eatTicks = 32;
    @ConfigDoc(value = "Foods vanilla eats in the short time.", impact = "Add foods that eat quickly.")
    List<String> quickEatItems = new ArrayList<>(List.of("minecraft:dried_kelp"));
    @ConfigDoc(value = "Vanilla ticks to eat the quick foods.", impact = "Match the game's quick eating time.")
    int quickEatTicks = 16;
    @ConfigDoc(value = "Foods vanilla takes longer to finish.", impact = "Add foods that take longer.")
    List<String> slowEatItems = new ArrayList<>(List.of("minecraft:honey_bottle"));
    @ConfigDoc(value = "Vanilla ticks to finish the slow foods.", impact = "Match the game's slow eating time.")
    int slowEatTicks = 40;
    @ConfigDoc(value = "Items that count as food to the game but are not hurried.", impact = "Add items to leave at vanilla speed.")
    List<String> excludedItems = new ArrayList<>(List.of("minecraft:potion", "minecraft:milk_bucket",
        "minecraft:ominous_bottle"));
    @ConfigDoc(value = "Vanilla ticks a crossbow takes to charge without Quick Charge.", impact = "Match the game's charge time.")
    int crossbowChargeTicks = 25;
    @ConfigDoc(value = "Ticks each Quick Charge level takes off the charge.", impact = "Match the game's Quick Charge.")
    int quickChargeTicksPerLevel = 5;
    @ConfigDoc(value = "Ticks a crossbow's use runs past its charge.", impact = "Match the game's crossbow use length.")
    int crossbowReleaseTicks = 3;
    @ConfigDoc(value = "Ticks after raising at which a shield no longer raised loses its stamp.", impact = "Lower values check sooner.")
    int raiseCheckTicks = 2;
  }
}
