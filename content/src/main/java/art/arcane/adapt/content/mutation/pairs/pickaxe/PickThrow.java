package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * Pickaxes leading Axes, first ability: swap hands with a pickaxe throws it like a war axe. At the far end it mines the
 * ore it bit into, its whole vein with Motherlode, bores the 3 by 3 face of natural rock, or smashes the creature it
 * hit and the hostiles around it, then flies home with the drops and the wear of what it broke.
 */
public final class PickThrow extends PairAbility<PickThrow.Config> {
  private static final String CUE_OUT = "out";
  private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();
  private final AxeSmash smash = new AxeSmash(this, (PlayerRef player, List<LivingRef> hit) -> { });
  private Subscription bound = Subscription.NONE;

  public PickThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    requires(Worldsplitter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, PickaxesDeclarations.KEY, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    flights.clear();
    super.unregister();
  }

  /** The gesture without the mod, or while the binding still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, PickaxesDeclarations.KEY) || !holds(player)) {
      return;
    }
    press(player);
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Flight flight = flights.remove(e.player().uuid());
    if (flight != null) {
      for (ItemRef item : flight.cargo) {
        safeGiveItem(e.player(), item);
      }
    }
  }

  private boolean holds(PlayerRef player) {
    return player.isOnline() && !player.isSneaking() && getActiveLevel(player) > 0
        && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  private boolean press(PlayerRef player) {
    if (!holds(player) || !player.gameMode().isSurvivalLike()) {
      return false;
    }
    Flight flight = flights.get(player.uuid());
    if (flight != null && flight.until > AdaptApi.clock().millis()) {
      return false;
    }
    return fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    if (splitter == null || !ItemKinds.isPickaxe(hand)) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    int level = use.level();
    double range = byLevel(config.rangeByLevel, level);
    int flightTicks = Math.max(1, (int) Math.ceil(range / config.speed));
    double damage = Math.max(config.minDamage, player.attributeValue(Attributes.ATTACK_DAMAGE));
    long cooldown = cooldownMillis(level);
    ItemRef tool = hand.copy();
    if (!tool.isUnbreakable() && tool.maxDamage() > 0) {
      tool.setDamage(Math.min(tool.maxDamage() - 1, tool.damage() + config.throwDurability));
    }
    Vec3 look = player.eyeLocation().direction().normalize();
    Flight flight = new Flight(tool, player.inventory().heldSlot(), look, level, damage,
        AdaptApi.clock().millis() + flightTicks * 50L + config.returnGraceMillis);
    AxeThrow.Toss toss = new AxeThrow.Toss(cooldown, damage, config.speed, true, config.throwDurability, flightTicks);
    if (!splitter.throwing.throwItem(player, hand, toss, (PlayerRef owner, AxeThrow.ItemHit hit) ->
        AdaptApi.scheduler().runEntity(player, () -> landed(player, flight, hit)))) {
      return Outcome.MISSED;
    }
    flights.put(player.uuid(), flight);
    HudStatus.cooldown(player, this, cooldown);
    cue(player.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_PICK_THROW, FxArgs.builder()
            .flag(CUE_OUT, true).vector("direction", look).number("reach", range).id("block", tool.type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.POOF, 3, look.x(), look.y(), look.z(), 0.1D, 0.02D)
            .sound(Sounds.ITEM_TRIDENT_THROW, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  private void landed(PlayerRef player, Flight flight, AxeThrow.ItemHit hit) {
    Loc impact = hit.at();
    int broken = 0;
    boolean ore = false;
    Id material = flight.tool.type();
    if (player.isOnline() && hit.entity() != null) {
      strike(player, flight, hit.entity(), impact);
    } else if (player.isOnline() && hit.block() != null) {
      material = hit.block().type();
      ore = PickaxeVein.isOre(material);
      broken = mine(player, flight, hit.block(), ore);
    }
    boolean bit = broken > 0 || hit.entity() != null;
    if (impact != null) {
      Id struck = material;
      boolean veinOre = ore;
      cue(impact, new FxCue(PickaxesDeclarations.CUE_PICK_THROW, FxArgs.builder().flag(CUE_OUT, false)
              .id("block", struck).flag("ore", veinOre).flag("bit", bit)
              .vector("direction", flight.look).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
              .particle(Particles.POOF, 4, 0, 0, 0, 0.2D, 0.02D)
              .sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 1.1F)
              .sound(Sounds.ITEM_TRIDENT_RETURN, 0.5F, 0.6F));
    }
    deliver(player, flight);
  }

  /** A creature hit: the smash around the impact at half the throw's damage, and a shred stack on all it struck. */
  private void strike(PlayerRef player, Flight flight, LivingRef struck, Loc impact) {
    Config config = getConfig();
    AxesKit.addSunder(player, struck, 1);
    double share = flight.damage * config.smashShare;
    smash.smash(player, impact, byLevel(config.smashRadiusByLevel, flight.level), share, share, config.smashForce, true,
        UnaryOperator.identity(), (LivingRef target) -> !target.uuid().equals(struck.uuid()),
        (@Nullable List<LivingRef> hit) -> {
          if (hit != null) {
            for (LivingRef target : hit) {
              AxesKit.addSunder(player, target, 1);
            }
          }
        });
  }

  /** The ore, its Motherlode vein, or the face of natural rock, broken with the thrown pickaxe; blocks broken. */
  private int mine(PlayerRef player, Flight flight, BlockRef block, boolean ore) {
    Config config = getConfig();
    List<BlockRef> cells = new ArrayList<>();
    if (ore) {
      cells.add(block);
      Motherlode motherlode = owned(Motherlode.ID, Motherlode.class);
      if (motherlode != null && motherlode.getActiveLevel(player) > 0) {
        cells.addAll(motherlode.veinOf(player, block, config.maxVein));
      }
    } else if (PickaxeSignals.NATURAL_ROCK.contains(block.type())) {
      cells.addAll(face(block, flight.look, config.faceRadius));
    }
    int[] broken = new int[1];
    List<ItemRef> drops = BonusBreaks.collectDrops(player, () -> {
      for (BlockRef cell : cells) {
        if (!BonusBreaks.canCharge(flight.tool, 1)) {
          break;
        }
        if (!PickaxeSignals.NATURAL_ROCK.contains(cell.type()) && !PickaxeVein.isOre(cell.type())
            || Mutations.farmed(cell) || !reachable(cell) || !canBlockBreak(player, cell.location())) {
          continue;
        }
        if (BonusBreaks.breakBlockWith(player, cell, flight.tool, 1, BonusBreaks.Drops.RETURN)) {
          broken[0]++;
        }
      }
    });
    flight.cargo.addAll(drops);
    flight.owed += broken[0];
    return broken[0];
  }

  private static boolean reachable(BlockRef cell) {
    return !AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(cell.location());
  }

  /** The block and the cells around it in the plane the throw struck, {@code radius} out along both other axes. */
  static List<BlockRef> face(BlockRef origin, Vec3 look, int radius) {
    double ax = Math.abs(look.x());
    double ay = Math.abs(look.y());
    double az = Math.abs(look.z());
    List<BlockRef> cells = new ArrayList<>();
    for (int u = -radius; u <= radius; u++) {
      for (int v = -radius; v <= radius; v++) {
        if (ay > ax && ay > az) {
          cells.add(origin.relative(u, 0, v));
        } else if (ax > az) {
          cells.add(origin.relative(0, u, v));
        } else {
          cells.add(origin.relative(u, v, 0));
        }
      }
    }
    cells.remove(origin);
    cells.add(0, origin);
    return cells;
  }

  /** Waits for the pickaxe to be back in its slot, then charges what it broke and hands over what it mined. */
  private void deliver(PlayerRef player, Flight flight) {
    Config config = getConfig();
    int[] waited = new int[1];
    TaskHandle[] task = new TaskHandle[1];
    task[0] = AdaptApi.scheduler().repeatEntity(player, () -> {
      waited[0] += config.pollTicks;
      ItemRef slot = player.inventory().item(flight.slot);
      boolean home = slot != null && !slot.isEmpty() && slot.type().equals(flight.tool.type());
      if (!home && waited[0] < config.deliveryTicks) {
        return;
      }
      if (home && flight.owed > 0 && !slot.isUnbreakable() && slot.maxDamage() > 0) {
        slot.setDamage(Math.min(slot.maxDamage() - 1, slot.damage() + flight.owed));
        player.inventory().setItem(flight.slot, slot);
      }
      for (ItemRef item : flight.cargo) {
        safeGiveItem(player, item);
      }
      flight.cargo.clear();
      flights.remove(player.uuid(), flight);
      task[0].cancel();
    }, config.pollTicks, config.pollTicks, () -> flights.remove(player.uuid(), flight));
  }

  /** One throw in the air or on its way home. */
  private static final class Flight {
    final ItemRef tool;
    final int slot;
    final Vec3 look;
    final int level;
    final double damage;
    final long until;
    final List<ItemRef> cargo = new ArrayList<>();
    int owed;

    Flight(ItemRef tool, int slot, Vec3 look, int level, double damage, long until) {
      this.tool = tool;
      this.slot = slot;
      this.look = look;
      this.level = level;
      this.damage = damage;
      this.until = until;
    }
  }

  @ConfigDescription("Swap hands with a pickaxe to throw it: it mines ore or bores rock at the far end, or smashes what it hits, then returns with the drops.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the pickaxe flies at levels 1, 2 and 3.", impact = "Higher values reach farther walls and targets.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Blocks the thrown pickaxe travels each tick.", impact = "Higher values shorten the flight.")
    double speed = 2D;
    @ConfigDoc(value = "Blocks around the impact where hostiles take the smash, at levels 1, 2 and 3.", impact = "Higher values smash a wider crowd.")
    double[] smashRadiusByLevel = {2D, 3D, 3D};
    @ConfigDoc(value = "Share of the throw's damage the smash deals to each hostile around the impact.", impact = "Higher values hurt the crowd more.")
    double smashShare = 0.5D;
    @ConfigDoc(value = "Knockback strength of the smash, 0.2 to 2.", impact = "Higher values throw hostiles farther.")
    double smashForce = 1D;
    @ConfigDoc(value = "Damage of a throw when the pickaxe has less attack damage than this.", impact = "Higher values make weak pickaxes throw harder.")
    double minDamage = 1D;
    @ConfigDoc(value = "Durability the pickaxe loses for each throw, on top of each block it breaks.", impact = "Higher values wear the pickaxe faster.")
    int throwDurability = 2;
    @ConfigDoc(value = "Most vein blocks broken beyond the struck ore with Motherlode, under Motherlode's own cap.", impact = "Higher values take bigger veins.")
    int maxVein = 64;
    @ConfigDoc(value = "Blocks out from the struck block that a rock bore reaches in each direction.", impact = "1 bores a 3 by 3 face; higher values bore wider.")
    int faceRadius = 1;
    @ConfigDoc(value = "Milliseconds past its flight time before a new throw is allowed again regardless of the return.", impact = "Higher values wait longer for a lost pickaxe.")
    long returnGraceMillis = 4_000L;
    @ConfigDoc(value = "Ticks between checks that the pickaxe is back in its slot.", impact = "Higher values deliver the drops later.")
    int pollTicks = 2;
    @ConfigDoc(value = "Ticks after the impact before the drops are handed over even if the pickaxe is not back.", impact = "Higher values wait longer for the return.")
    int deliveryTicks = 200;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
