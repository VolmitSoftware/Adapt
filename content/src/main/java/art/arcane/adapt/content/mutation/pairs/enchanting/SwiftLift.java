package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Architect, third ability: an Efficiency book used on one of your Elevator blocks links it to an
 * elevator farther away, and a Feather Falling book makes trips down from it land softly.
 */
public final class SwiftLift extends PairAbility<SwiftLift.Config> {
  private static final Rgb RUNE_LINE = new Rgb(120, 170, 255);
  private static final int LINK_TICKS = 200;
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");
  private static final DataKey<Integer> ELEVATOR = DataKey.adapt("elevator", DataCodecs.INT);
  private static final DataKey<Integer> TARGET_UP = DataKey.adapt("target_up", DataCodecs.INT);
  private static final DataKey<Integer> TARGET_DOWN = DataKey.adapt("target_down", DataCodecs.INT);
  private static final DataKey<Byte> SOFT = DataKey.adapt("enchanting-soft-lift", DataCodecs.BYTE);

  private final Map<UUID, Long> landing = new ConcurrentHashMap<>();

  public SwiftLift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeBonusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null || !block.hasData()
        || !block.data().has(ELEVATOR) || getActiveLevel(player) <= 0 || !EnchantingPairKit.isChargeableBook(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, block.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    BlockRef block = e == null ? null : e.clickedBlock();
    PlayerRef player = use.player();
    ItemRef book = player.inventory().mainHand();
    if (block == null) {
      return Outcome.MISSED;
    }
    boolean used = false;
    if (book.storedEnchantments().containsKey(EFFICIENCY)) {
      used = link(block, block.data().getOrDefault(ELEVATOR, 0) + byLevel(getConfig().rangeBonusByLevel, use.level()));
      if (used) {
        showLinks(player, block);
      }
    }
    if (book.storedEnchantments().containsKey(FEATHER_FALLING) && !block.data().has(SOFT)) {
      block.data().set(SOFT, (byte) 1);
      used = true;
    }
    if (!used) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    EnchantingCues.play(this, block.center().add(0, 0.6D, 0), EnchantingDeclarations.CUE_LIFT_LINK, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.4F));
    return Outcome.INSTANT;
  }

  /** A rune line from the elevator to each elevator it links to, drawn for the owner alone. */
  private static void showLinks(PlayerRef player, BlockRef elevator) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player)) {
      return;
    }
    int up = elevator.data().getOrDefault(TARGET_UP, 0);
    int down = elevator.data().getOrDefault(TARGET_DOWN, 0);
    String key = elevator.x() + "," + elevator.y() + "," + elevator.z();
    MarkStyle style = MarkStyle.outline(RUNE_LINE);
    if (up > 0) {
      marks.line(EnchantingDeclarations.MARK_CHANNEL_SWIFT_LIFT, key + ":up", player, elevator.center(),
          elevator.relative(BlockFace.UP, up).center(), style, LINK_TICKS);
    }
    if (down > 0) {
      marks.line(EnchantingDeclarations.MARK_CHANNEL_SWIFT_LIFT, key + ":down", player, elevator.center(),
          elevator.relative(BlockFace.DOWN, down).center(), style, LINK_TICKS);
    }
  }

  /** Links the elevator to the nearest elevator above and below it within {@code reach}; true when a new link formed. */
  private static boolean link(BlockRef elevator, int reach) {
    boolean linked = false;
    for (BlockFace face : new BlockFace[]{BlockFace.UP, BlockFace.DOWN}) {
      for (int distance = 1; distance <= reach; distance++) {
        BlockRef other = elevator.relative(face, distance);
        int y = other.y();
        if (y < elevator.world().minHeight() || y >= elevator.world().maxHeight()) {
          break;
        }
        if (!other.hasData() || !other.data().has(ELEVATOR)) {
          continue;
        }
        DataKey<Integer> outward = face == BlockFace.UP ? TARGET_UP : TARGET_DOWN;
        DataKey<Integer> back = face == BlockFace.UP ? TARGET_DOWN : TARGET_UP;
        if (elevator.data().getOrDefault(outward, 0) != distance) {
          elevator.data().set(outward, distance);
          other.data().set(back, distance);
          linked = true;
        }
        break;
      }
    }
    return linked;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.to() == null || e.from().world() == null || e.to().y() >= e.from().y()) {
      return;
    }
    BlockRef under = e.from().world().blockAt(e.from()).relative(BlockFace.DOWN);
    if (under.hasData() && under.data().has(SOFT)) {
      landing.put(player.uuid(), System.currentTimeMillis() + getConfig().landingWindowMillis);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long until = landing.remove(player.uuid());
    if (until != null && until >= System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  /** Block data outlives the block, so a broken elevator's softening is dropped and a new elevator there starts plain. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    unsoften(e.block());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockPlaceEvent e) {
    if (!e.protectionProbe()) {
      unsoften(e.block());
    }
  }

  private static void unsoften(BlockRef block) {
    if (block.hasData() && block.data().has(SOFT)) {
      block.data().remove(SOFT);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.remove(e.player().uuid());
  }

  @ConfigDescription("Efficiency and Feather Falling books used on an Elevator block reach farther and land softly.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra blocks an Efficiency book lets the elevator link across at levels 1, 2 and 3.", impact = "Higher values link elevators farther apart.")
    int[] rangeBonusByLevel = {4, 8, 12};
    @ConfigDoc(value = "Milliseconds after a trip down in which fall damage is taken away.", impact = "Higher values forgive slower landings.")
    long landingWindowMillis = 3_000L;
  }
}
