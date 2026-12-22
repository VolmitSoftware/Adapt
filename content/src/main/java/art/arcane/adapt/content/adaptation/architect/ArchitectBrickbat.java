package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.BlockFling;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.content.mutation.pairs.rift.RiftEnderStash;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.RayHit;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/**
 * Punching a creature, or swinging at one in reach, while holding a placeable block throws one block from the stack at
 * it. The block hits by its weight and drops where it lands; glass and ice shatter as they would when broken by hand.
 */
public class ArchitectBrickbat extends SimpleAdaptation<ArchitectBrickbat.Config> {
  public static final Id ID = Id.adapt("architect/brickbat");
  public static final PlayerPreference<CommonPreferences.Toggle> AIR_THROWS = CommonPreferences.toggle("air-throws",
      Text.key("adapt.architectbrickbat.preferences.air-throws"), CommonPreferences.Toggle.ON);
  private static final Set<String> HELD_SHAPES = Set.of("_door", "_bed", "_banner", "_sign", "_button", "_pressure_plate",
      "_carpet", "_sapling", "_torch", "_rail", "_head", "_skull");
  private static final Set<String> HELD_KINDS = Set.of("tnt", "scaffolding", "ladder", "cobweb", "lever", "redstone_wire",
      "tripwire", "snow", "sugar_cane", "bamboo", "cactus", "dragon_egg", "turtle_egg", "sniffer_egg", "frogspawn",
      "powder_snow", "pointed_dripstone", "big_dripleaf", "small_dripleaf");
  private static final double LAUNCH_CUE_LEAD = 1.5D;
  private static final Set<String> SHATTERING = Set.of("ice", "packed_ice", "blue_ice", "brittle_ice", "glass", "glass_pane");
  private static final double RETURN_SEARCH_RADIUS = 1.5D;
  private static final int RETURN_WAIT_TICKS = 5;
  private static final List<BiConsumer<PlayerRef, LivingRef>> HIT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, ToDoubleFunction<PlayerRef>> COOLDOWN_FACTORS = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleFunction<PlayerRef>> RANGE_BONUSES = new ConcurrentHashMap<>();

  private final Cooldowns cooldowns = cooldowns();
  private final AxeThrow throwing = new AxeThrow(this, cooldowns, new AxeThrow.Rules() {
    @Override
    public AxeThrow.Toss toss(int level, Id axe) {
      return new AxeThrow.Toss(0L, 0D, 0D, false, 0, 0);
    }

    @Override
    public boolean ignorePassiveMobs() {
      return false;
    }

    @Override
    public boolean strikes(UUID ownerId, LivingRef target) {
      return target.tameOwner() == null && hits(target);
    }

    @Override
    public void thrown(PlayerRef player) {
    }

    @Override
    public void hit(PlayerRef owner, LivingRef target) {
      addStat(owner, "architect.brickbat.hits", 1);
      if (!(target instanceof PlayerRef) && MobOrigin.paysKillReward(getSkill(), owner, target)) {
        xp(owner, target.location(), getConfig().xpPerHit, "architect:brickbat");
      }
      if (target.isDead() && masterworked(owner)) {
        cooldowns.clear(owner.uuid());
      }
      for (BiConsumer<PlayerRef, LivingRef> listener : HIT_LISTENERS) {
        try {
          listener.accept(owner, target);
        } catch (Throwable error) {
          AdaptApi.log().error("Brickbat hit listener failed", error);
        }
      }
    }

    @Override
    public void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef ball, int flightTicks) {
    }

    @Override
    public void flingFx(PlayerRef owner, Loc spawn, EntityRef ball, BlockStateRef block, int flightTicks) {
      if (!ThrownPort.current().available()) {
        BlockFling.launchFx(ArchitectBrickbat.this, owner, spawn, ball, block, flightTicks);
        return;
      }
      Vec3 heading = ball.velocity().lengthSquared() > 1.0E-6D ? ball.velocity().normalize() : spawn.direction();
      Fx.cue(ArchitectBrickbat.this, spawn.add(heading.multiply(LAUNCH_CUE_LEAD)), new FxCue(ArchitectDeclarations.Cues.BRICK_LAUNCH, FxArgs.builder()
              .id("block", block.type()).vector("direction", heading).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> BlockFling.launchFallback(fallback, ArchitectBrickbat.this, owner, ball, block, flightTicks));
      BrickbatHits.launched(owner, block.type(), ball);
    }

    @Override
    public void flingHit(PlayerRef owner, ThrownHit hit, ItemRef look) {
      BrickbatHits.moddedHit(owner, hit, look);
    }

    @Override
    public void impactFx(PlayerRef owner, Loc impact, BlockStateRef block) {
      if (ThrownPort.current().available()) {
        Fx.cue(ArchitectBrickbat.this, impact, new FxCue(ArchitectDeclarations.Cues.BRICK_IMPACT,
                FxArgs.builder().id("block", block.type()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> BlockFling.impactFx(ArchitectBrickbat.this, owner, impact, block));
        return;
      }
      BlockFling.impactFx(ArchitectBrickbat.this, owner, impact, block);
    }

    @Override
    public void breakFx(PlayerRef owner, Loc impact) {
    }

    @Override
    public void hitFx(PlayerRef owner, LivingRef target) {
      if (!ThrownPort.current().available()) {
        BlockFling.hitFx(ArchitectBrickbat.this, owner, target);
      }
    }

    @Override
    public void struck(PlayerRef owner, LivingRef target, ItemRef thrown) {
      boolean modded = ThrownPort.current().available();
      if (!modded) {
        BlockFling.hitFx(ArchitectBrickbat.this, owner, target);
      }
      double push = knockback(heft(thrown.type()), getConfig());
      if (push <= 0D) {
        return;
      }
      Vec3 away = target.location().position().subtract(owner.location().position()).withY(0D);
      if (away.lengthSquared() < 1.0E-4D) {
        return;
      }
      target.setVelocity(target.velocity().add(away.normalize().multiply(push)).add(0D, push * 0.35D, 0D));
      if (modded) {
        return;
      }
      Fx.now(ArchitectBrickbat.this, target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
          .burst(Particles.blockCrack(items().blockState(thrown.type())), 6, 0.4D);
    }

    @Override
    public void returnFx(PlayerRef owner) {
    }
  });

  public ArchitectBrickbat() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bricks"));
    setInterval(4470);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bricks"))
        .key("challenge_architect_brickbat_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_architect_brickbat_500", "architect.brickbat.hits", 500, 600);
  }

  @Override
  protected void onRuntimeActivated() {
    throwing.activate();
  }

  @Override
  public void unregister() {
    throwing.close();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AIR_THROWS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    double f = getLevelPercent(level);
    statLore(v, TextFormat.RED, "x ", Format.f(damageMultiplier(f, getConfig()), 2), 1);
    statLore(v, TextFormat.GREEN, "+ ", Format.f(range(f), 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(cooldownMillis(heft(Id.minecraft("stone")), f, getConfig()), 1), 3);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    if (hurl(p, target)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onDamageSeen(EntityDamageByEntityEvent e) {
    throwing.entityDamaged(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    PlayerRef p = e.player();
    if (!preferenceEnabled(p, AIR_THROWS) || throwing.consumeBreakSwing(p)) {
      return;
    }
    ItemRef hand = p.inventory().mainHand();
    if (!throwable(hand)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    Loc eye = p.eyeLocation();
    RayHit hit = p.world().rayTrace(eye.position(), eye.direction().normalize(), range(p, getLevelPercent(level)), false,
        0.3D, (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid()));
    if (hit != null && hit.entity() instanceof LivingRef target) {
      hurl(p, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    throwing.blockBroken(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    throwing.projectileHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    throwing.entityRemoved(e);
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
  public void on(PlayerJoinEvent event) {
    throwing.joined(event.player());
  }

  @Handle
  public void on(PlayerQuitEvent event) {
    throwing.quit(event.player());
  }

  private boolean hits(LivingRef target) {
    return !(target instanceof PlayerRef) || getConfig().hitPlayers;
  }

  /** Throws one block from the main hand at {@code target}; true when it flew. */
  private boolean hurl(PlayerRef p, LivingRef target) {
    ItemRef hand = p.inventory().mainHand();
    if (!throwable(hand) || !aimable(p, target)) {
      return false;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    double f = getLevelPercent(level);
    Id type = hand.type();
    double heft = heft(type);
    long cooldown = throwWait(p, cooldownMillis(heft, f, getConfig()));
    double distance = p.eyeLocation().position().distance(BlockFling.aimPoint(target, 0));
    if (distance > range(p, f) + 1D || !cooldowns.isReady(p.uuid(), cooldown) || !p.hasLineOfSight(target)
        || !canDamageTarget(p, target)) {
      return false;
    }
    ItemOps items = items();
    ItemRef carried = hand.copyWithAmount(1);
    boolean[] taken = new boolean[1];
    if (!payItemCost(p, "throw", items.create(type), 1, () -> {
      ItemRef held = p.inventory().mainHand();
      if (held.amount() > 1) {
        held.setAmount(held.amount() - 1);
        p.inventory().setMainHand(held);
      } else {
        p.inventory().setMainHand(items.empty());
      }
      taken[0] = true;
      return true;
    })) {
      return false;
    }
    if (!fly(p, target, carried, taken[0] && !shatters(type), damage(heft, f, getConfig()))) {
      if (taken[0]) {
        giveBack(p, carried);
      }
      return false;
    }
    cooldowns.mark(p.uuid(), cooldown);
    addStat(p, "architect.brickbat.thrown", 1);
    return true;
  }

  private boolean aimable(PlayerRef p, LivingRef target) {
    return !target.uuid().equals(p.uuid()) && target.tameOwner() == null && hits(target) && target.world().equals(p.world());
  }

  private boolean fly(PlayerRef p, LivingRef target, ItemRef carried, boolean keeps, double damage) {
    Loc eye = p.eyeLocation();
    double distance = eye.position().distance(BlockFling.aimPoint(target, 0));
    Loc spawn = eye.add(eye.direction().normalize().multiply(0.6D));
    int ticks = BlockFling.flightTicks(distance, getConfig().throwSpeed);
    Vec3 velocity = BlockFling.launch(spawn.position(), BlockFling.aimPoint(target, ticks), ticks);
    if (BrickbatHits.carried(p)) {
      velocity = velocity.add(p.velocity().withY(0D));
    }
    BlockStateRef block = items().blockState(carried.type());
    AxeThrow.Fling fling = new AxeThrow.Fling(carried, block, carried, velocity, damage, false, keeps,
        ticks + getConfig().flightGraceTicks, null);
    return throwing.fling(p, spawn, fling, getConfig().maxInFlight);
  }

  /**
   * Throws one {@code block} at {@code target} on Brickbat's arc for {@code damage}, under Brickbat's player, pet and
   * protection rules and its natural-mob XP, with no level, range or wind-up check. A spent item is taken from the
   * thrower's inventory and drops where it lands; an unspent one vanishes. False when the block did not fly.
   */
  public static boolean launch(PlayerRef thrower, ItemRef block, LivingRef target, double damage, boolean spendItem) {
    return AdaptApi.content().adaptation(ID).orElse(null) instanceof ArchitectBrickbat brickbat
        && brickbat.launchBlock(thrower, block, target, damage, spendItem);
  }

  private boolean launchBlock(PlayerRef thrower, ItemRef block, LivingRef target, double damage, boolean spendItem) {
    if (!throwable(block) || !aimable(thrower, target) || !canDamageTarget(thrower, target)) {
      return false;
    }
    ItemRef carried = block.copyWithAmount(1);
    if (spendItem) {
      ItemRef paid = BuildPayment.player(thrower).take(carried);
      if (paid == null) {
        return false;
      }
      carried = paid;
    }
    if (!fly(thrower, target, carried, spendItem && !shatters(carried.type()), damage)) {
      if (spendItem) {
        giveBack(thrower, carried);
      }
      return false;
    }
    addStat(thrower, "architect.brickbat.thrown", 1);
    return true;
  }

  /** Runs after every Brickbat throw damaged a creature, past Brickbat's protection and friendly-fire checks. */
  public static Subscription onHit(BiConsumer<PlayerRef, LivingRef> listener) {
    HIT_LISTENERS.add(listener);
    return () -> HIT_LISTENERS.remove(listener);
  }

  /** The strongest active cooldown reduction applies to the next throw. */
  public static Subscription throwWaitFactor(Id source, ToDoubleFunction<PlayerRef> factor) {
    COOLDOWN_FACTORS.put(source, factor);
    return () -> COOLDOWN_FACTORS.remove(source, factor);
  }

  public static long throwWait(PlayerRef player, long baseMillis) {
    double share = 1D;
    for (ToDoubleFunction<PlayerRef> factor : COOLDOWN_FACTORS.values()) {
      double offered = factor.applyAsDouble(player);
      if (Double.isFinite(offered) && offered > 0D) {
        share = Math.min(share, offered);
      }
    }
    return Math.max(0L, Math.round(baseMillis * share));
  }

  /** Lets {@code source} raise a player's throw range; the largest of Brickbat's own and every bonus wins. */
  public static Subscription rangeBonus(Id source, ToDoubleFunction<PlayerRef> range) {
    RANGE_BONUSES.put(source, range);
    return () -> RANGE_BONUSES.remove(source, range);
  }

  /**
   * Takes back the item a landed throw dropped and hands it to {@code owner}: inventory first, then their ender chest,
   * then their feet. A drop not on the ground yet is collected when it lands, within a few ticks. False when the throw
   * leaves nothing to return.
   */
  public boolean returnBrick(PlayerRef owner, BrickbatHits.Throw hit) {
    if (!owner.isOnline() || shatters(hit.block()) || hit.impact().world() == null) {
      return false;
    }
    if (collectBrick(owner, hit)) {
      return true;
    }
    AtomicBoolean collected = new AtomicBoolean();
    for (int wait = 1; wait <= RETURN_WAIT_TICKS; wait++) {
      AdaptApi.scheduler().runAt(hit.impact(), () -> {
        if (!collected.get() && collectBrick(owner, hit)) {
          collected.set(true);
        }
      }, wait);
    }
    return true;
  }

  private static boolean collectBrick(PlayerRef owner, BrickbatHits.Throw hit) {
    if (!owner.isOnline()) {
      return false;
    }
    for (EntityRef near : hit.impact().world().nearbyEntities(hit.impact().position(), RETURN_SEARCH_RADIUS,
        RETURN_SEARCH_RADIUS, RETURN_SEARCH_RADIUS)) {
      if (near instanceof ItemEntityRef drop && !drop.isDead() && drop.item() != null
          && hit.block().equals(drop.item().type())) {
        ItemRef item = drop.item().copy();
        drop.remove();
        for (ItemRef leftover : owner.inventory().addItem(item)) {
          if (!RiftEnderStash.store(owner, leftover)) {
            owner.world().dropItem(owner.location().position(), leftover);
          }
        }
        return true;
      }
    }
    return false;
  }

  private static void giveBack(PlayerRef p, ItemRef item) {
    for (ItemRef leftover : p.inventory().addItem(item)) {
      p.world().dropItem(p.location().position(), leftover);
    }
  }

  /** A plain placeable block: no contents, no special state, breakable, and not a thin or living thing. */
  public static boolean throwable(ItemRef hand) {
    if (hand == null || hand.isEmpty() || !hand.type().isMinecraft() || hand.maxDamage() > 0) {
      return false;
    }
    Id type = hand.type();
    ItemOps items = items();
    if (!items.isBlock(type) || items.hasBlockEntity(type) || items.blockHardness(type) < 0F
        || HELD_KINDS.contains(type.path())) {
      return false;
    }
    for (String shape : HELD_SHAPES) {
      if (type.path().endsWith(shape)) {
        return false;
      }
    }
    BlockStateRef state = items.blockState(type);
    return state != null && !state.isAir();
  }

  /** Glass and ice break into nothing, as they do when broken without Silk Touch. */
  static boolean shatters(Id type) {
    String path = type.path();
    return SHATTERING.contains(path) || ((path.endsWith("_stained_glass") || path.endsWith("_stained_glass_pane"))
        && !path.startsWith("tinted"));
  }

  /**
   * How hard a block hits: the square root of its hardness (capped at 50) plus the base-ten log of its blast
   * resistance, so obsidian, ancient debris and anvils hit hard while wool, leaves and glass barely sting.
   */
  public static double heft(Id type) {
    ItemOps items = items();
    return heft(items.blockHardness(type), items.blastResistance(type));
  }

  static double heft(double hardness, double blastResistance) {
    return Math.sqrt(Math.max(0D, Math.min(50D, hardness))) + Math.log10(1D + Math.max(0D, blastResistance));
  }

  static double damageMultiplier(double levelPercent, Config config) {
    return config.damageMultiplierBase + (levelPercent * config.damageMultiplierFactor);
  }

  static double damage(double heft, double levelPercent, Config config) {
    return Math.max(config.minDamage, Math.min(config.maxDamage, heft * damageMultiplier(levelPercent, config)));
  }

  /** Heavier blocks take longer to wind up; levels shorten every wind-up by the same share. */
  static long cooldownMillis(double heft, double levelPercent, Config config) {
    double wound = config.cooldownMillisBase + (heft * config.cooldownMillisPerHeft);
    return (long) (wound * (1D - (Math.min(1D, levelPercent) * config.cooldownLevelReduction)));
  }

  static double knockback(double heft, Config config) {
    return heft < config.knockbackHeft ? 0D : Math.min(config.maxKnockback, heft * config.knockbackPerHeft);
  }

  double range(double levelPercent) {
    return getConfig().rangeBase + (levelPercent * getConfig().rangeFactor);
  }

  double range(PlayerRef p, double levelPercent) {
    double best = range(levelPercent);
    for (ToDoubleFunction<PlayerRef> bonus : RANGE_BONUSES.values()) {
      best = Math.max(best, bonus.applyAsDouble(p));
    }
    return best;
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  @ConfigDescription("Punch or swing at a creature with a block in hand to throw one block at it; heavier blocks hit harder.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Throw range in blocks at level 0.", impact = "Higher values let throws reach farther targets.")
    double rangeBase = 4.25;
    @ConfigDoc(value = "Range in blocks added at maximum level.", impact = "Higher values grow the range faster with level.")
    double rangeFactor = 23.75;
    @ConfigDoc(value = "Damage per point of block heft at level 0.", impact = "Higher values make every block hit harder.")
    double damageMultiplierBase = 0.9;
    @ConfigDoc(value = "Damage per point of heft added at maximum level.", impact = "Higher values reward leveling with stronger throws.")
    double damageMultiplierFactor = 0.6;
    @ConfigDoc(value = "Least damage any thrown block deals.", impact = "Higher values make soft blocks sting more.")
    double minDamage = 0.5;
    @ConfigDoc(value = "Most damage one thrown block deals.", impact = "Lower values cap obsidian and netherite throws sooner.")
    double maxDamage = 12;
    @ConfigDoc(value = "Wind-up in milliseconds for a weightless block at level 0.", impact = "Higher values slow every throw.")
    double cooldownMillisBase = 700;
    @ConfigDoc(value = "Wind-up in milliseconds added per point of block heft.", impact = "Higher values slow heavy blocks more than light ones.")
    double cooldownMillisPerHeft = 260;
    @ConfigDoc(value = "Share of the wind-up removed at maximum level.", impact = "Higher values let high levels throw more often.")
    double cooldownLevelReduction = 0.4;
    @ConfigDoc(value = "Heft at which a thrown block starts to knock its target back.", impact = "Lower values let lighter blocks shove.")
    double knockbackHeft = 3;
    @ConfigDoc(value = "Knockback speed per point of heft.", impact = "Higher values shove targets farther.")
    double knockbackPerHeft = 0.06;
    @ConfigDoc(value = "Most knockback speed a thrown block adds.", impact = "Lower values keep heavy throws from flinging targets.")
    double maxKnockback = 0.6;
    @ConfigDoc(value = "Blocks per tick a thrown block travels, before its arc.", impact = "Higher values give flatter, faster throws.")
    double throwSpeed = 1.2;
    @ConfigDoc(value = "Whether thrown blocks may be aimed at and hit other players where PvP is allowed.", impact = "True lets blocks be thrown at players.")
    boolean hitPlayers = false;
    @ConfigDoc(value = "Ticks a thrown block may fly past its planned arc before it drops on its own.", impact = "Higher values let missed throws fall farther.")
    int flightGraceTicks = 20;
    @ConfigDoc(value = "Most thrown blocks in the air on the server at once.", impact = "Lower values cap the server cost of many builders fighting at once.")
    int maxInFlight = 64;
    @ConfigDoc(value = "XP for each throw that hits a natural mob.", impact = "Higher values speed up Architect from fighting with thrown blocks.")
    double xpPerHit = 3;

    public Config() {
      baseCost = 3;
      initialCost = 2;
      costFactor = 0.6;
      maxLevel = 5;
    }
  }
}
