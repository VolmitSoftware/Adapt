package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.BlockFling;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Axes, first ability: the spade key throws the held shovel like a throwing axe. Where it lands on
 * natural soft ground it digs out the face it struck, deeper at level 3, and the drops ride back with it; a creature
 * it hits takes the best hotbar axe's damage and a Sundering Cleave stack. The exact stack flies through
 * {@link AxeThrow#fling}, so every end of the flight gives it back once.
 */
public final class ThrownSpade extends PairAbility<ThrownSpade.Config> {
  private static final int HOTBAR = 9;
  private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();
  private final Map<UUID, Flight> balls = new ConcurrentHashMap<>();
  private final ThreadLocal<Flight> launching = new ThreadLocal<>();
  private final AxeThrow throwing = new AxeThrow(this, cooldowns(), new AxeThrow.Rules() {
    @Override
    public AxeThrow.Toss toss(int level, Id axe) {
      return new AxeThrow.Toss(0L, 0D, 0D, true, 0, 0);
    }

    @Override
    public boolean ignorePassiveMobs() {
      return false;
    }

    @Override
    public boolean strikes(UUID ownerId, LivingRef target) {
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      return owner != null && TargetRules.harmable(ThrownSpade.this, owner, target)
          && (target instanceof PlayerRef || !TargetRules.claimed(target));
    }

    @Override
    public void thrown(PlayerRef player) {
    }

    @Override
    public void hit(PlayerRef owner, LivingRef target) {
    }

    @Override
    public void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef axe, int flightTicks) {
    }

    @Override
    public void flingFx(PlayerRef owner, Loc spawn, EntityRef ball, @Nullable BlockStateRef block, int flightTicks) {
      Flight flight = launching.get();
      if (flight != null) {
        flight.ball = ball.uuid();
        balls.put(ball.uuid(), flight);
      }
    }

    @Override
    public void landed(PlayerRef owner, UUID axe, Loc impact, boolean quiet) {
      Flight flight = balls.get(axe);
      if (flight != null) {
        land(owner, flight, impact);
      }
    }

    @Override
    public void breakFx(PlayerRef owner, Loc impact) {
    }

    @Override
    public void hitFx(PlayerRef owner, LivingRef target) {
    }

    @Override
    public int returnTicks() {
      return Math.max(0, getConfig().returnTicks);
    }

    @Override
    public void returnFlight(PlayerRef owner, Loc impact, ItemRef item, int ticks) {
      BlockFling.returnFlight(ThrownSpade.this, owner, impact, item, ticks);
    }

    @Override
    public void returnFx(PlayerRef owner) {
      arrived(owner);
    }
  });
  private Subscription bound = Subscription.NONE;

  public ThrownSpade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int side = byLevel(getConfig().faceByLevel, level);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, side + " x " + side + " x " + byLevel(getConfig().depthByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    throwing.activate();
    bound = BindingRoute.on(this, ExcavationDeclarations.SPADE, this::press);
  }

  @Override
  public void unregister() {
    bound.cancel();
    throwing.close();
    flights.clear();
    balls.clear();
    super.unregister();
  }

  /** The gesture without the mod, or while the spade key still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, ExcavationDeclarations.SPADE) || !holds(player)) {
      return;
    }
    press(player);
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Flight flight = balls.get(e.projectile().uuid());
    if (flight != null && e.hitEntity() == null && e.hitBlock() != null) {
      flight.block = e.hitBlock();
      flight.face = e.hitFace();
    }
    throwing.projectileHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    throwing.entityRemoved(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    throwing.entityDamaged(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    throwing.entityDied(e);
  }

  @Handle
  public void on(ChunkEntitiesEvent e) {
    if (e.phase() == ChunkEntitiesEvent.Phase.LOAD) {
      throwing.sweep(e.entities());
    }
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    throwing.joined(e.player());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    Flight flight = flights.remove(e.player().uuid());
    if (flight != null) {
      balls.remove(flight.ball);
      for (ItemRef item : flight.cargo) {
        e.player().world().dropItem(e.player().location().position(), item);
      }
      flight.cargo.clear();
    }
    throwing.quit(e.player());
  }

  private boolean holds(PlayerRef player) {
    return player.isOnline() && !player.isSneaking() && getActiveLevel(player) > 0
        && ItemKinds.isShovel(player.inventory().mainHand());
  }

  private void press(PlayerRef player) {
    if (!holds(player) || !player.gameMode().isSurvivalLike()) {
      return;
    }
    Flight stale = flights.get(player.uuid());
    if (stale != null) {
      if (stale.until > AdaptApi.clock().millis()) {
        return;
      }
      settle(player, stale, null);
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    Config config = getConfig();
    int level = use.level();
    if (!ItemKinds.isShovel(hand) || !canPay(hand, reserve(level))) {
      return Outcome.MISSED;
    }
    ItemRef carried = hand.copy();
    if (!carried.isUnbreakable() && carried.maxDamage() > 0) {
      carried.setDamage(carried.damage() + config.throwDurability);
    }
    double range = byLevel(config.rangeByLevel, level);
    int flightTicks = Math.max(1, (int) Math.ceil(range / Math.max(0.1D, config.speed)));
    Vec3 look = player.eyeLocation().direction().normalize();
    Loc spawn = player.eyeLocation().add(look.x() * 0.6D, look.y() * 0.6D - 0.2D, look.z() * 0.6D);
    Flight flight = new Flight(carried, level, look, axeDamage(player),
        AdaptApi.clock().millis() + (flightTicks + Math.max(0, config.returnTicks)) * 50L + config.lostAfterMillis);
    AxeThrow.Fling fling = new AxeThrow.Fling(carried, null, carried.copyWithAmount(1), look.multiply(config.speed),
        flight.damage, true, true, flightTicks, (PlayerRef owner, LivingRef target, Loc impact) -> strike(owner, flight,
        target));
    launching.set(flight);
    boolean flying;
    try {
      flying = throwing.fling(player, spawn, fling, config.maxInFlight);
    } finally {
      launching.remove();
    }
    if (!flying) {
      if (flight.ball != null) {
        balls.remove(flight.ball);
      }
      return Outcome.MISSED;
    }
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    flights.put(player.uuid(), flight);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    ExcavationFidelity.cue(this, spawn, "thrown_spade", FxArgs.builder().flag("out", true).vector("direction", look)
            .number("reach", range).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(dirt()), 4, look.x(), look.y(), look.z(), 0.1D, 0.02D)
            .sound(Sounds.ITEM_TRIDENT_THROW, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  /** The shovel struck a creature: the best hotbar axe's damage as ability damage, and one Sundering Cleave stack. */
  private void strike(PlayerRef owner, Flight flight, LivingRef target) {
    if (!owner.isOnline() || target.isDead()) {
      return;
    }
    flight.struck = true;
    AbilityDamage.deal(target, flight.damage, owner);
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    if (cleave != null) {
      cleave.shredAt(owner, target, getConfig().sunderStacks, cleave.getShredPerStack(1), getConfig().sunderStacks);
    }
  }

  /** At the impact: digs the struck face of natural soft ground with the flying shovel and loads the drops. */
  private void land(PlayerRef owner, Flight flight, Loc impact) {
    BlockRef struck = flight.block;
    int dug = 0;
    if (owner.isOnline() && struck != null && !flight.struck && natural(owner, struck)) {
      BlockFace face = flight.face != null ? flight.face : facing(flight.look);
      List<BlockRef> cells = face(struck, face, byLevel(getConfig().faceByLevel, flight.level),
          byLevel(getConfig().depthByLevel, flight.level));
      int before = flight.tool.damage();
      int[] broken = new int[1];
      List<ItemRef> drops = BonusBreaks.collectDrops(owner, () -> {
        for (BlockRef cell : cells) {
          if (BonusBreaks.canCharge(flight.tool, getConfig().durabilityPerBlock) && natural(owner, cell)
              && BonusBreaks.breakBlockWith(owner, cell, flight.tool, getConfig().durabilityPerBlock,
              BonusBreaks.Drops.RETURN)) {
            broken[0]++;
          }
        }
      });
      dug = broken[0];
      flight.cargo.addAll(drops);
      flight.owed += Math.max(0, flight.tool.damage() - before);
      if (dug > 0) {
        addStat(owner, "excavation.thrown-spade.blocks", dug);
      }
    }
    Id ground = struck == null ? dirt().type() : struck.type();
    int count = dug;
    boolean hit = flight.struck;
    ExcavationFidelity.cue(this, impact, "thrown_spade", FxArgs.builder().flag("out", false).flag("hit", hit)
            .integer("dug", count).id("block", ground).vector("direction", flight.look).build(), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
          if (count > 0 && struck != null) {
            fx.particle(Particles.blockCrack(dirt()), 10, 0D, 0.2D, 0D, 0.4D, 0.05D);
          }
          fx.sound(count > 0 ? Sounds.BLOCK_GRAVEL_BREAK : Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.9F)
              .sound(Sounds.ITEM_TRIDENT_RETURN, 0.6F, 0.8F);
        });
  }

  /** The shovel is back in the inventory: the wear of what it dug lands on it and the drops come with it. */
  private void arrived(PlayerRef owner) {
    Flight flight = flights.remove(owner.uuid());
    if (flight != null) {
      settle(owner, flight, flight);
    }
  }

  private void settle(PlayerRef owner, Flight flight, @Nullable Flight returned) {
    flights.remove(owner.uuid(), flight);
    if (flight.ball != null) {
      balls.remove(flight.ball);
    }
    if (returned != null && flight.owed > 0) {
      wear(owner, flight);
    }
    for (ItemRef item : flight.cargo) {
      safeGiveItem(owner, item);
    }
    flight.cargo.clear();
  }

  /** Finds the returned stack, the main hand first, and charges the blocks it dug, never breaking it. */
  private static void wear(PlayerRef owner, Flight flight) {
    int held = owner.inventory().heldSlot();
    List<Integer> order = new ArrayList<>();
    order.add(held);
    for (int slot = 0; slot < owner.inventory().size(); slot++) {
      if (slot != held) {
        order.add(slot);
      }
    }
    for (int slot : order) {
      ItemRef item = owner.inventory().item(slot);
      if (item != null && !item.isEmpty() && item.isSimilar(flight.thrown) && item.damage() == flight.thrown.damage()) {
        if (!item.isUnbreakable() && item.maxDamage() > 0) {
          item.setDamage(Math.min(item.maxDamage() - 1, item.damage() + flight.owed));
          owner.inventory().setItem(slot, item);
        }
        return;
      }
    }
  }

  /** Natural soft ground the player may break: placed, farmed and protected cells are never dug from range. */
  private boolean natural(PlayerRef owner, BlockRef cell) {
    return cell.isSolid() && Landshaper.isSoft(owner, cell) && !XpProvenance.isPlayerPlaced(cell)
        && !Mutations.farmed(cell) && reachable(cell) && canBlockBreak(owner, cell.location());
  }

  private static boolean reachable(BlockRef cell) {
    return !AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(cell.location());
  }

  /** Durability the shovel must have left to fly at {@code level}: the throw, the whole face and the spare. */
  int reserve(int level) {
    int side = byLevel(getConfig().faceByLevel, level);
    return getConfig().throwDurability + (side * side * byLevel(getConfig().depthByLevel, level)
        * getConfig().durabilityPerBlock) + getConfig().spareDurability;
  }

  static boolean canPay(ItemRef tool, int reserve) {
    return tool.isUnbreakable() || tool.maxDamage() <= 0 || tool.maxDamage() - tool.damage() > reserve;
  }

  /** The best axe on the hotbar's melee damage, or the configured floor when there is none. */
  private double axeDamage(PlayerRef player) {
    double best = 0D;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isAxe(item)) {
        best = Math.max(best, AxeThrow.meleeBaseDamage(item.type()));
      }
    }
    return Math.max(getConfig().minDamage, best);
  }

  /**
   * The cells of the face dug where the shovel struck {@code origin} through {@code face}: a {@code side} square
   * across the face, the struck cell first, and {@code depth} layers into the ground.
   */
  static List<BlockRef> face(BlockRef origin, BlockFace face, int side, int depth) {
    int nx = face.dx();
    int ny = face.dy();
    int nz = face.dz();
    int low = side >= 3 ? -(side / 2) : 0;
    int high = low + Math.max(1, side) - 1;
    List<BlockRef> cells = new ArrayList<>();
    for (int layer = 0; layer < Math.max(1, depth); layer++) {
      for (int v = high; v >= low; v--) {
        for (int u = low; u <= high; u++) {
          int dx;
          int dy;
          int dz;
          if (ny != 0) {
            dx = u;
            dy = 0;
            dz = v;
          } else if (nx != 0) {
            dx = 0;
            dy = v;
            dz = u;
          } else {
            dx = u;
            dy = v;
            dz = 0;
          }
          cells.add(origin.relative(dx - nx * layer, dy - ny * layer, dz - nz * layer));
        }
      }
    }
    cells.remove(origin);
    cells.add(0, origin);
    return cells;
  }

  /** The face a throw along {@code look} strikes: the side of the block that looks back at the thrower. */
  static BlockFace facing(Vec3 look) {
    double ax = Math.abs(look.x());
    double ay = Math.abs(look.y());
    double az = Math.abs(look.z());
    if (ay >= ax && ay >= az) {
      return look.y() > 0D ? BlockFace.DOWN : BlockFace.UP;
    }
    if (ax >= az) {
      return look.x() > 0D ? BlockFace.WEST : BlockFace.EAST;
    }
    return look.z() > 0D ? BlockFace.NORTH : BlockFace.SOUTH;
  }

  private static BlockStateRef dirt() {
    return AdaptApi.platform().host().items().blockState(Id.minecraft("dirt"));
  }

  /** One shovel in the air or on its way home, with the drops and wear it carries back. */
  private static final class Flight {
    final ItemRef thrown;
    final ItemRef tool;
    final int level;
    final Vec3 look;
    final double damage;
    final long until;
    final List<ItemRef> cargo = new ArrayList<>();
    volatile @Nullable UUID ball;
    volatile @Nullable BlockRef block;
    volatile @Nullable BlockFace face;
    volatile boolean struck;
    int owed;

    Flight(ItemRef thrown, int level, Vec3 look, double damage, long until) {
      this.thrown = thrown.copy();
      this.tool = thrown.copy();
      this.level = level;
      this.look = look;
      this.damage = damage;
      this.until = until;
    }
  }

  @ConfigDescription("Press the spade key to throw your shovel: it digs the soft ground where it lands, strikes what it hits with your axe's damage and returns.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the shovel flies at levels 1, 2 and 3.", impact = "Higher values dig and strike farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Side of the square face dug where the shovel lands, at levels 1, 2 and 3.", impact = "Higher values dig a wider hole.")
    int[] faceByLevel = {2, 3, 3};
    @ConfigDoc(value = "Layers of the face dug into the ground at levels 1, 2 and 3.", impact = "Higher values dig a deeper hole.")
    int[] depthByLevel = {1, 1, 2};
    @ConfigDoc(value = "Blocks the shovel travels each tick.", impact = "Higher values shorten the flight.")
    double speed = 1.6D;
    @ConfigDoc(value = "Ticks the shovel takes to fly back after it lands.", impact = "Higher values show a slower return.")
    int returnTicks = 10;
    @ConfigDoc(value = "Shovel durability each throw costs.", impact = "Higher values wear the shovel faster.")
    int throwDurability = 1;
    @ConfigDoc(value = "Shovel durability each dug block costs.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Durability the shovel keeps after paying for the throw and a full face; a shovel that cannot keep it is not thrown.", impact = "Higher values keep worn shovels in the hand sooner.")
    int spareDurability = 2;
    @ConfigDoc(value = "Damage the shovel deals when no axe on the hotbar hits harder.", impact = "Higher values make throws without an axe stronger.")
    double minDamage = 2D;
    @ConfigDoc(value = "Sundering Cleave stacks a hit leaves on the creature.", impact = "Higher values strip more armor per throw.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Milliseconds after the flight and return before a throw that never came back no longer blocks the next one.", impact = "Higher values wait longer for a lost shovel.")
    long lostAfterMillis = 4_000L;
    @ConfigDoc(value = "Most thrown shovels in the air on the server at once.", impact = "Higher values allow more throws at a time.")
    int maxInFlight = 64;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
