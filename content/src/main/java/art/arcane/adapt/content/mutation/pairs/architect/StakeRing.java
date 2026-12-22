package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PenRing;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Axes, second ability: where a thrown axe lands, a ring of log stakes two high bursts up around the
 * landing point and pens the mobs inside. A mob your blows knock into a stake takes a stake hit and a Sunder stack. The
 * stakes are paid from your logs, one log per two stake blocks, and fold back into your inventory; logs still out are
 * owed in the player file, so a crash returns them on the next join.
 */
public final class StakeRing extends PairAbility<StakeRing.Config> {
  private static final Id KEY = Id.adapt("architect/stake_ring");
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "stake_ring");
  private final MutationStore.PlayerSlot<List<String>> owed = MutationStore.player(this, "owed", DataCodecs.STRING_LIST, 2048);
  private final Set<Ring> rings = ConcurrentHashMap.newKeySet();
  private volatile boolean striking;

  public StakeRing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
    AxesKit.onImpact(KEY, this::landed);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Ring ring : List.copyOf(rings)) {
      ring.stop();
    }
    rings.clear();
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
    statLore(v, Format.duration(byLevel(getConfig().standMillisByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().stakeDamageByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      landed(impact);
    }
  }

  private void landed(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) <= 0 || stakeLog(player) == null) {
      return;
    }
    Loc at = impact.hitEntity() != null ? impact.hitEntity().location() : impact.at();
    fire(player, impact.hitEntity(), at, false, at);
  }

  /** Marks a mob the owner just struck near one of their rings, so a stake it is knocked into hurts it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (striking || rings.isEmpty() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef attacker = attacker(e);
    if (attacker == null) {
      return;
    }
    for (Ring ring : rings) {
      if (ring.owner().equals(attacker.uuid()) && ring.near(victim.location(), 1D)) {
        ring.knocked().put(victim.uuid(), new Knock(victim, ring.age() + getConfig().knockWindowTicks));
      }
    }
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    List<String> debt = owed.get(player);
    if (debt == null || terrain.live(player) > 0) {
      return;
    }
    for (Map.Entry<Id, Integer> logs : read(debt).entrySet()) {
      Erasing.giveBack(player, logs.getKey(), player.world().blockAt(player.location()), logs.getValue());
    }
    owed.clear(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = context(Loc.class);
    PlayerRef player = use.player();
    Id log = stakeLog(player);
    if (at == null || log == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    double dx = player.location().x() - at.x();
    double dz = player.location().z() - at.z();
    if (Math.sqrt((dx * dx) + (dz * dz)) < radius + getConfig().playerGap + 0.5D) {
      return Outcome.MISSED;
    }
    int standTicks = ticks(byLevel(getConfig().standMillisByLevel, level));
    PenRing pen = PenRing.raise(terrain, this, player, at, radius, getConfig().stakeHeight, log,
        standTicks + getConfig().leaseGraceTicks, getConfig().playerGap, ticks(byLevel(getConfig().holdMillisByLevel, level)));
    if (pen == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = pen.lease().cells();
    Map<Id, Integer> paid = new HashMap<>();
    if (player.gameMode().isSurvivalLike()) {
      int need = (cells.size() + getConfig().stakesPerLog - 1) / getConfig().stakesPerLog;
      if (count(player) < need) {
        pen.close();
        return Outcome.MISSED;
      }
      paid = pay(player, log, need);
      adjust(player, paid, 1);
    }
    Ring ring = new Ring(player.uuid(), at, radius, level, pen, paid, new ConcurrentHashMap<>(), new ConcurrentHashMap<>(),
        new int[1], new TaskHandle[1]);
    rings.add(ring);
    ring.check()[0] = AdaptApi.scheduler().repeatAt(at, () -> check(ring), getConfig().checkTicks, getConfig().checkTicks);
    AdaptApi.scheduler().runAt(at, () -> fold(ring, log), standTicks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "architect.stake-ring.rings", 1);
    cue(at, new FxCue(ArchitectDeclarations.Cues.STAKE_RING, args(log, radius, getConfig().stakeHeight, false)),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(log)), radius, Math.min(32, cells.size()), 0.1D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  /** Every few ticks: a mob knocked into a stake within its window takes a stake hit, at most once a second. */
  private void check(Ring ring) {
    int now = ring.clock()[0] += getConfig().checkTicks;
    if (!ring.pen().lease().live()) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(ring.owner());
    if (player == null || !player.isOnline()) {
      return;
    }
    List<BlockRef> cells = ring.pen().lease().cells();
    for (Knock knock : List.copyOf(ring.knocked().values())) {
      LivingRef mob = knock.mob();
      if (knock.until() < now || mob.isDead() || !mob.isValid()) {
        ring.knocked().remove(mob.uuid());
        continue;
      }
      Integer last = ring.lastHit().get(mob.uuid());
      if ((last != null && now - last < getConfig().stakeGateTicks)
          || !touches(mob.boundingBox().expand(getConfig().touchReach), cells) || !TargetRules.harmable(this, player, mob)) {
        continue;
      }
      ring.lastHit().put(mob.uuid(), now);
      ring.knocked().remove(mob.uuid());
      strike(player, mob, ring.level());
    }
  }

  private void strike(PlayerRef player, LivingRef mob, int level) {
    striking = true;
    try {
      AbilityDamage.deal(mob, byLevel(getConfig().stakeDamageByLevel, level), player);
    } finally {
      striking = false;
    }
    AxesKit.addSunder(player, mob, getConfig().sunderStacks);
    addStat(player, "architect.stake-ring.stake-hits", 1);
    cue(FxAnchors.contact(mob, mob.location()), new FxCue(ArchitectDeclarations.Cues.STAKE_RING, FxArgs.builder().flag("hit", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.CRIT, 5, 0.3D)
            .sound(WOOD_HIT, 0.8F, 0.6F));
  }

  /** The stakes fold back: the cells clear and the paid logs come home. */
  private void fold(Ring ring, Id log) {
    if (!rings.remove(ring)) {
      return;
    }
    ring.stop();
    PlayerRef player = AdaptApi.platform().host().player(ring.owner());
    if (player == null || !player.isOnline()) {
      return;
    }
    BlockRef at = ring.center().world().blockAt(ring.center());
    for (Map.Entry<Id, Integer> logs : ring.paid().entrySet()) {
      Erasing.giveBack(player, logs.getKey(), at, logs.getValue());
    }
    adjust(player, ring.paid(), -1);
    cue(ring.center(), new FxCue(ArchitectDeclarations.Cues.STAKE_RING, args(log, ring.radius(), getConfig().stakeHeight, true)),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_WOOD_PLACE, 0.6F, 0.8F));
  }

  private static FxArgs args(Id log, double radius, int height, boolean fold) {
    return FxArgs.builder().id("block", log).number("radius", radius).integer("height", height).flag("fold", fold).build();
  }

  /** The thrower, for a blow, a thrown axe or an ability strike credited to a player. */
  private static @Nullable PlayerRef attacker(EntityDamageByEntityEvent e) {
    if (e.causingEntity() instanceof PlayerRef player) {
      return player;
    }
    return e.damager() instanceof ProjectileRef ball ? AxesKit.thrower(ball) : null;
  }

  private static boolean touches(Box body, List<BlockRef> cells) {
    for (BlockRef cell : cells) {
      if (body.overlaps(new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D))) {
        return true;
      }
    }
    return false;
  }

  /** The log the stakes are cut from: the first log or wood stack in the inventory; null when the player carries none. */
  private static @Nullable Id stakeLog(PlayerRef player) {
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && ItemKinds.isLog(item.type())) {
        return item.type();
      }
    }
    return null;
  }

  private static int count(PlayerRef player) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && ItemKinds.isLog(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  /** Takes {@code need} logs, the stake's own kind first, then any other log or wood. */
  private static Map<Id, Integer> pay(PlayerRef player, Id first, int need) {
    Map<Id, Integer> paid = new HashMap<>();
    int left = need - player.inventory().removeItem(first, need);
    if (left < need) {
      paid.put(first, need - left);
    }
    for (ItemRef item : player.inventory().contents()) {
      if (left <= 0) {
        break;
      }
      if (item != null && !item.isEmpty() && ItemKinds.isLog(item.type())) {
        Id type = item.type();
        int taken = player.inventory().removeItem(type, left);
        left -= taken;
        if (taken > 0) {
          paid.merge(type, taken, Integer::sum);
        }
      }
    }
    return paid;
  }

  private void adjust(PlayerRef player, Map<Id, Integer> logs, int sign) {
    Map<Id, Integer> debts = read(owed.get(player));
    for (Map.Entry<Id, Integer> log : logs.entrySet()) {
      int left = debts.getOrDefault(log.getKey(), 0) + (sign * log.getValue());
      if (left > 0) {
        debts.put(log.getKey(), left);
      } else {
        debts.remove(log.getKey());
      }
    }
    List<String> lines = new ArrayList<>(debts.size());
    for (Map.Entry<Id, Integer> debt : debts.entrySet()) {
      lines.add(debt.getKey() + "=" + debt.getValue());
    }
    owed.set(player, lines.isEmpty() ? null : lines);
  }

  private static Map<Id, Integer> read(@Nullable List<String> lines) {
    Map<Id, Integer> debts = new HashMap<>();
    if (lines == null) {
      return debts;
    }
    for (String line : lines) {
      int split = line.lastIndexOf('=');
      Id type = split <= 0 ? null : Id.tryParse(line.substring(0, split));
      if (type != null) {
        try {
          debts.merge(type, Integer.parseInt(line.substring(split + 1)), Integer::sum);
        } catch (NumberFormatException ignored) {
          AdaptApi.log().verbose("Stake Ring skipped an unreadable owed line " + line);
        }
      }
    }
    return debts;
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  /** A standing ring: who raised it, where, the logs it holds, and the mobs struck near it with their stake gates. */
  private record Ring(UUID owner, Loc center, double radius, int level, PenRing pen, Map<Id, Integer> paid,
                      Map<UUID, Knock> knocked, Map<UUID, Integer> lastHit, int[] clock, TaskHandle[] check) {
    int age() {
      return clock[0];
    }

    boolean near(Loc at, double margin) {
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      return at.world().uid().equals(center.world().uid()) && Math.sqrt((dx * dx) + (dz * dz)) <= radius + margin;
    }

    void stop() {
      TaskHandle task = check[0];
      check[0] = null;
      if (task != null) {
        task.cancel();
      }
      pen.close();
    }
  }

  private record Knock(LivingRef mob, int until) {
  }

  @ConfigDescription("A thrown axe landing raises a ring of log stakes that pens the mobs inside and hurts those knocked into it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ring radius in blocks at levels 1, 2 and 3.", impact = "Higher values pen a wider pack.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the stakes stand at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the pack penned longer.")
    long[] standMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "How long the ring pulls escaping mobs inside at levels 1, 2 and 3, in milliseconds.", impact = "Higher values delay escape through gaps.")
    long[] holdMillisByLevel = {4_000L, 5_000L, 6_000L};
    @ConfigDoc(value = "Damage a mob knocked into a stake takes at levels 1, 2 and 3.", impact = "Higher values make the stakes hurt more.")
    double[] stakeDamageByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Sunder stacks a stake hit adds.", impact = "Higher values strip more armor.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Stake height in blocks.", impact = "Higher values stop jumping mobs; 2 already holds most.")
    int stakeHeight = 2;
    @ConfigDoc(value = "Stake blocks one log pays for.", impact = "Higher values make rings cheaper.")
    int stakesPerLog = 2;
    @ConfigDoc(value = "Cells within this many blocks of a player stay open, and the axe must land at least this far past the ring from you.", impact = "Higher values keep the ring farther from players.")
    int playerGap = 2;
    @ConfigDoc(value = "Ticks after your blow during which a mob hitting a stake counts as knocked into it.", impact = "Higher values forgive slow knockback.")
    int knockWindowTicks = 15;
    @ConfigDoc(value = "Ticks between stake hits on the same mob.", impact = "Lower values let stakes hit more often.")
    int stakeGateTicks = 20;
    @ConfigDoc(value = "Ticks between stake contact checks.", impact = "Lower values catch contact sooner at a small cost.")
    int checkTicks = 5;
    @ConfigDoc(value = "How close a mob's body must come to a stake to touch it, in blocks.", impact = "Higher values count near misses.")
    double touchReach = 0.1D;
    @ConfigDoc(value = "Ticks the stakes stay held past the fold, so the fold always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
