package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerHarvestBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Discovery leading Herbalism, third ability: sneak and swap hands with a hoe in a biome you have visited and its
 * plants burst up round you for a few seconds: berry thorns, cactus, vine walls, dripleaf, grass, kelp, roots or
 * mushrooms, each hampering the mobs inside. Players are only briefly slowed and never hurt by them.
 */
public final class NativeThicket extends PairAbility<NativeThicket.Config> {
  static final Id CUE = Id.adapt("discovery/native_thicket");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id POISON = Id.minecraft("poison");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "discovery-herbalism-native-thicket");
  private final Map<UUID, Thicket> thickets = playerState();

  public NativeThicket(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Thicket thicket : List.copyOf(thickets.values())) {
      thicket.close();
    }
    thickets.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || !ItemKinds.isHoe(player.inventory().mainHand())
        || !readyToFire(player)) {
      return;
    }
    Loc at = player.location();
    ThicketPlants.Kind kind = ThicketPlants.kind(player.world().blockAt(at).biome());
    BlockRef ground = player.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    if (kind != null && ThicketPlants.natural(ground) && visited(player) && fire(player, null, at, false, kind)) {
      e.setCancelled(true);
    }
  }

  /** Whether Discovery or Trailblazer has a record of the player in the biome they stand in. */
  boolean visited(PlayerRef player) {
    Id biome = player.world().blockAt(player.location()).biome();
    PlayerProfile data = getPlayer(player);
    return biome != null && data != null
        && (data.discoveries(DiscoveryKind.BIOME).contains(biome.toString()) || FirstVisits.biomeLogged(data, biome));
  }

  @Override
  public Outcome run(BlockUse use) {
    ThicketPlants.Kind kind = context(ThicketPlants.Kind.class);
    return kind != null && raise(use.player(), use.level(), kind) ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Raises a {@code kind} thicket round the player; false when no plant could stand. */
  boolean raise(PlayerRef player, int level, ThicketPlants.Kind kind) {
    Config c = getConfig();
    Thicket old = thickets.remove(player.uuid());
    if (old != null) {
      old.close();
    }
    Loc center = player.location();
    if (!canBlockPlace(player, center)) {
      return false;
    }
    int radius = byLevel(c.radiusByLevel, level);
    int ticks = (int) Math.max(1L, byLevel(c.lifeMillisByLevel, level) / 50L);
    List<TemporaryTerrain.BlockChange> changes = ThicketPlants.plan(center, kind, radius, c.wallHeight, c.snap);
    Thicket thicket = new Thicket(kind, center, radius, byLevel(c.damageByLevel, level),
        AdaptApi.clock().millis() + (ticks * 50L));
    int batch = Math.max(1, c.plantsPerTick);
    boolean solid = kind == ThicketPlants.Kind.CACTUS || kind == ThicketPlants.Kind.VINES
        || kind == ThicketPlants.Kind.DRIPLEAF;
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 0, solid, true, null);
    for (int from = 0, delay = 0; from < changes.size(); from += batch, delay++) {
      List<TemporaryTerrain.BlockChange> part = changes.subList(from, Math.min(changes.size(), from + batch));
      if (delay == 0) {
        thicket.lay(terrain.place(player, part, ticks, rules));
        continue;
      }
      int wait = delay;
      AdaptApi.scheduler().runAt(center, () -> {
        if (thickets.get(player.uuid()) == thicket) {
          thicket.lay(terrain.place(player, part, Math.max(1, ticks - wait), rules));
        }
      }, wait);
    }
    if (!thicket.standing()) {
      return false;
    }
    thickets.put(player.uuid(), thicket);
    thicket.task = AdaptApi.scheduler().repeatAt(center, () -> tend(player, thicket), c.areaTicks, c.areaTicks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(player, thicket, false);
    addStat(player, "discovery.herbalism.native-thicket.raised", 1);
    return true;
  }

  /** One pass of the thicket over what stands in it; the thicket ends when its time is up or its plants are gone. */
  void tend(PlayerRef owner, Thicket thicket) {
    long now = AdaptApi.clock().millis();
    if (thickets.get(owner.uuid()) != thicket || now >= thicket.until || !thicket.standing()) {
      thickets.remove(owner.uuid(), thicket);
      thicket.close();
      cue(owner, thicket, true);
      return;
    }
    Config c = getConfig();
    double reach = thicket.radius + 1D;
    Box area = new Box(thicket.center.x() - reach, thicket.center.y() - c.snap - 1D, thicket.center.z() - reach,
        thicket.center.x() + reach, thicket.center.y() + c.wallHeight + c.snap + 1D, thicket.center.z() + reach);
    for (EntityRef entity : thicket.center.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (living.isDead() || !living.isValid()) {
        continue;
      }
      boolean in = inside(thicket, living);
      if (living instanceof PlayerRef walker) {
        slowPlayer(thicket, walker, in, now);
      } else if (in && TargetRules.harmable(this, owner, living)) {
        hamper(owner, thicket, living, now);
      } else {
        thicket.onLeaf.remove(living.uuid());
      }
    }
  }

  /** Whether the creature stands in one of the thicket's plants, or for cactus touches one. */
  boolean inside(Thicket thicket, LivingRef living) {
    Loc at = living.location();
    BlockRef feet = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    if (terrain.owns(feet)) {
      return true;
    }
    if (thicket.kind != ThicketPlants.Kind.CACTUS) {
      return false;
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        if (terrain.owns(feet.relative(dx, 0, dz))) {
          return true;
        }
      }
    }
    return false;
  }

  private void hamper(PlayerRef owner, Thicket thicket, LivingRef mob, long now) {
    Config c = getConfig();
    boolean boss = TargetRules.isBoss(mob);
    double perPass = c.areaTicks / 20D;
    double share = boss ? c.bossDamageShare : 1D;
    int slowTicks = c.areaTicks + c.slowMarginTicks;
    switch (thicket.kind) {
      case THORNS, ROOTS -> {
        AbilityDamage.deal(mob, thicket.damage * perPass * share, owner);
        slow(mob, boss, slowTicks, thicket.kind == ThicketPlants.Kind.ROOTS ? c.rootSlowAmplifier : c.thornSlowAmplifier);
      }
      case CACTUS -> AbilityDamage.deal(mob, c.cactusDamage * perPass * share, owner);
      case GRASS, KELP -> slow(mob, boss, slowTicks, c.halfSpeedAmplifier);
      case MUSHROOMS -> {
        if (!boss) {
          mob.addEffect(EffectInstance.of(POISON, c.poisonTicks, 0));
        }
      }
      case DRIPLEAF -> {
        long since = thicket.onLeaf.computeIfAbsent(mob.uuid(), (UUID ignored) -> now);
        if (now - since >= c.tipMillis) {
          slow(mob, boss, c.tipTicks, c.tipSlowAmplifier);
          thicket.onLeaf.put(mob.uuid(), now);
        }
      }
      case VINES -> {
      }
    }
  }

  private static void slow(LivingRef mob, boolean boss, int ticks, int amplifier) {
    if (!boss) {
      mob.addEffect(EffectInstance.of(SLOWNESS, ticks, amplifier));
    }
  }

  /** A player in the plants is slowed a little, for at most the player slow window after walking in. */
  private void slowPlayer(Thicket thicket, PlayerRef walker, boolean in, long now) {
    if (!in) {
      thicket.entered.remove(walker.uuid());
      return;
    }
    long since = thicket.entered.computeIfAbsent(walker.uuid(), (UUID ignored) -> now);
    Config c = getConfig();
    if (now - since < c.playerSlowMillis) {
      long left = c.playerSlowMillis - (now - since);
      walker.addEffect(EffectInstance.of(SLOWNESS, (int) Math.max(1L, Math.min(c.areaTicks, left / 50L)), 0));
    }
  }

  /** Players are never caught by thicket plants; bosses are not held by them. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityInsideBlockEvent e) {
    if (terrain.owns(e.block()) && (e.entity() instanceof PlayerRef
        || (e.entity() instanceof LivingRef living && TargetRules.isBoss(living)))) {
      e.setCancelled(true);
    }
  }

  /** Thicket cactus and thorns never hurt a player. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByBlockEvent e) {
    if (e.entity() instanceof PlayerRef && e.damager() != null && terrain.owns(e.damager())) {
      e.setCancelled(true);
    }
  }

  /** A mob archer inside a vine thicket cannot shoot out of it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (e.shooter() instanceof PlayerRef) {
      return;
    }
    Loc at = e.shooter().location();
    for (Thicket thicket : thickets.values()) {
      if (thicket.kind == ThicketPlants.Kind.VINES && thicket.holds(at)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerHarvestBlockEvent e) {
    if (terrain.owns(e.harvestedBlock())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hasBlock() && terrain.owns(e.clickedBlock())) {
      e.setUseBlock(UseResult.DENY);
    }
  }

  private void cue(PlayerRef player, Thicket thicket, boolean fade) {
    FxArgs args = FxArgs.builder().number("radius", thicket.radius).id("plant", thicket.kind.first)
        .integer("ticks", fade ? getConfig().fadeTicks : thicket.radius).flag("fade", fade).build();
    cue(thicket.center, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(thicket.kind.first)), thicket.radius,
          Math.max(8, thicket.radius * 4), 0.2D);
      if (!fade) {
        fx.sound(thicket.kind.sound, 0.9F, 0.9F);
      }
    });
  }

  /** One raised thicket: what kind, where, how far, how hard it cuts, until when, and its plants. */
  static final class Thicket {
    final ThicketPlants.Kind kind;
    final Loc center;
    final int radius;
    final double damage;
    final long until;
    final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    final Map<UUID, Long> entered = new ConcurrentHashMap<>();
    final Map<UUID, Long> onLeaf = new ConcurrentHashMap<>();
    volatile @Nullable TaskHandle task;

    Thicket(ThicketPlants.Kind kind, Loc center, int radius, double damage, long until) {
      this.kind = kind;
      this.center = center;
      this.radius = radius;
      this.damage = damage;
      this.until = until;
    }

    void lay(TemporaryTerrain.@Nullable Lease lease) {
      if (lease != null) {
        leases.add(lease);
      }
    }

    boolean standing() {
      for (TemporaryTerrain.Lease lease : leases) {
        if (lease.live() && !lease.cells().isEmpty()) {
          return true;
        }
      }
      return false;
    }

    boolean holds(Loc at) {
      if (!at.sameWorld(center)) {
        return false;
      }
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return (dx * dx) + (dz * dz) <= (double) radius * radius && Math.abs(at.y() - center.y()) <= radius;
    }

    void close() {
      TaskHandle running = task;
      task = null;
      if (running != null) {
        running.cancel();
      }
      for (TemporaryTerrain.Lease lease : leases) {
        lease.release();
      }
    }
  }

  @ConfigDescription("Sneak and swap hands with a hoe to raise the plants of the biome you stand in round you, hampering the mobs inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thicket radius at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a pack.")
    int[] radiusByLevel = {5, 7, 9};
    @ConfigDoc(value = "How long the plants stand at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold mobs longer.")
    long[] lifeMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Damage per second of thorns and roots at levels 1, 2 and 3.", impact = "Higher values make the thicket deadlier.")
    double[] damageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Damage per second to a mob touching thicket cactus.", impact = "Higher values make a desert thicket deadlier.")
    double cactusDamage = 2D;
    @ConfigDoc(value = "Share of thicket damage a boss takes.", impact = "Higher values let the thicket hurt bosses more.")
    double bossDamageShare = 0.5D;
    @ConfigDoc(value = "Ticks between passes over what stands in the thicket.", impact = "Lower values react sooner but check more often.")
    int areaTicks = 10;
    @ConfigDoc(value = "Extra ticks each slow outlasts a pass.", impact = "Higher values keep mobs slowed a little after they leave.")
    int slowMarginTicks = 5;
    @ConfigDoc(value = "Slowness amplifier of thorns, 0 for Slowness I.", impact = "Higher values hold mobs in thorns harder.")
    int thornSlowAmplifier = 1;
    @ConfigDoc(value = "Slowness amplifier of nether roots, 0 for Slowness I.", impact = "Higher values hold mobs in roots harder.")
    int rootSlowAmplifier = 1;
    @ConfigDoc(value = "Slowness amplifier of grass and kelp, about half speed at 2.", impact = "Higher values slow mobs crossing them more.")
    int halfSpeedAmplifier = 2;
    @ConfigDoc(value = "Milliseconds a mob stands on dripleaf before it tips.", impact = "Lower values tip mobs sooner.")
    long tipMillis = 1_000L;
    @ConfigDoc(value = "Ticks a tipped mob staggers.", impact = "Higher values hold tipped mobs longer.")
    int tipTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of a tipped mob's stagger.", impact = "Higher values stop tipped mobs harder.")
    int tipSlowAmplifier = 3;
    @ConfigDoc(value = "Ticks of Poison I a mob in mushrooms takes.", impact = "Higher values poison longer.")
    int poisonTicks = 60;
    @ConfigDoc(value = "Milliseconds a player walking into the thicket is slowed at most.", impact = "Higher values slow players longer.")
    long playerSlowMillis = 2_000L;
    @ConfigDoc(value = "Height of the vine walls, in blocks.", impact = "Higher values block more of the view.")
    int wallHeight = 3;
    @ConfigDoc(value = "Blocks above or below your feet a plant may root.", impact = "Higher values follow uneven ground further.")
    int snap = 2;
    @ConfigDoc(value = "Most plants raised in one tick.", impact = "Lower values spread the wave over more ticks.")
    int plantsPerTick = 64;
    @ConfigDoc(value = "Ticks the plants take to wither back into the soil.", impact = "Higher values draw a slower fade.")
    int fadeTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
