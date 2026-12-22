package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.tragoul.ServantLifetime;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.pairs.DeathLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Architect, third ability: a servant raised by hand while you stand on a settled build of your own
 * becomes a sentinel. It holds its post inside the guard area, the chalk rectangle that contains it or a radius round
 * it, never expires while you are online in that world, has double health, takes no servant slot, and what it kills
 * drops nothing.
 */
public final class BoneSentinel extends ServantRaiseAbility<BoneSentinel.Config> {
  private static final long TICK_MILLIS = 500L;

  private final PlayerPlacements placed = new PlayerPlacements("tragoul-sentinel-build", 2_048);
  private final Map<UUID, Deque<MobRef>> sentinels = playerState();
  private final Map<UUID, Post> posts = new ConcurrentHashMap<>();
  private Subscription ended = Subscription.NONE;
  private long checkedAt;

  public BoneSentinel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
    requires(TragoulSkeletalServant.ID);
    setInterval(TICK_MILLIS);
  }

  /** Where a sentinel stands guard: its post, the world and the box it may not leave. */
  private record Post(UUID owner, MobRef mob, WorldRef world, Loc anchor, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                      long[] ringUntil) {
    boolean holds(Loc at) {
      return at.sameWorld(anchor) && at.x() >= minX && at.x() < maxX + 1D && at.z() >= minZ && at.z() < maxZ + 1D
          && at.y() >= minY && at.y() < maxY + 1D;
    }
  }

  @Override
  protected void onRuntimeActivated() {
    ended = TragoulSkeletalServant.onServant(getId(), new TragoulSkeletalServant.ServantListener() {
      @Override
      public void ended(UUID owner, MobRef servant) {
        forget(servant);
      }
    });
  }

  @Override
  public void unregister() {
    ended.cancel();
    ended = Subscription.NONE;
    for (UUID id : posts.keySet()) {
      unpost(id);
    }
    posts.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sentinelsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  /** What a sentinel kills drops nothing, pays no XP and bursts no nova, whatever else listens to the death. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LastDamage last = e.entity().lastDamage();
    EntityRef damager = last == null ? null : last.damager();
    if (damager instanceof ProjectileRef arrow) {
      damager = arrow.shooter();
    }
    if (damager != null && posts.containsKey(damager.uuid())) {
      DeathLoot.clear(e);
      e.entity().data().set(TragoulNova.HELD_KEY, Boolean.TRUE);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    dismiss(e.player().uuid());
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return settled(player) >= getConfig().minBuildBlocks;
  }

  /** Blocks of the player's own near their feet that were placed long enough ago to count. */
  private int settled(PlayerRef player) {
    Config c = getConfig();
    Loc at = player.location();
    BlockPos feet = new BlockPos(at.blockX(), at.blockY(), at.blockZ());
    return placed.placedSince(player, player.world(), feet, c.buildRadius, c.settleMillis).size();
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    TragoulSkeletalServant pack = ServantRaises.pack();
    PlayerRef player = use.player();
    if (servant == null || pack == null || !servant.isValid() || servant.isDead()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Loc at = servant.location();
    Post post = post(player, servant, at);
    posts.put(servant.uuid(), post);
    ServantLifetime.hold(servant, Long.MAX_VALUE);
    pack.slotWeight(servant, 0, 1);
    pack.order(servant, ServantOrder.hold(at));
    double base = servant.attributeValue(Attributes.MAX_HEALTH);
    double health = (Double.isNaN(base) ? 20D : base) * c.healthMultiplier;
    servant.setAttributeBase(Attributes.MAX_HEALTH, health);
    servant.setHealth(health);
    Deque<MobRef> mine = sentinels.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    MobRef oldest = null;
    synchronized (mine) {
      mine.removeIf((MobRef old) -> !old.isValid() || old.isDead());
      mine.addLast(servant);
      if (mine.size() > byLevel(c.sentinelsByLevel, use.level())) {
        oldest = mine.removeFirst();
      }
    }
    if (oldest != null) {
      pack.crumble(oldest);
    }
    ring(player, servant, post);
    addStat(player, "tragoul.bone-sentinel.sentinels", 1);
    return Outcome.INSTANT;
  }

  /** A chalk rectangle in the hotbar that holds the post, else a radius round it. */
  private Post post(PlayerRef player, MobRef servant, Loc at) {
    Config c = getConfig();
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ArchitectChalkLine.Rect rect = chalk == null ? null : chalk.rectangle(player);
    if (rect != null && rect.world().uid().equals(at.world().uid())
        && rect.max().x() - rect.min().x() + 1 <= c.maxGuideSize && rect.max().z() - rect.min().z() + 1 <= c.maxGuideSize
        && at.blockX() >= rect.min().x() && at.blockX() <= rect.max().x() && at.blockZ() >= rect.min().z()
        && at.blockZ() <= rect.max().z() && at.blockY() >= rect.min().y() - c.guideSlack
        && at.blockY() <= rect.max().y() + c.guideSlack) {
      return new Post(player.uuid(), servant, at.world(), at, rect.min().x(), rect.min().y() - c.guideSlack, rect.min().z(),
          rect.max().x(), rect.max().y() + c.guideSlack, rect.max().z(), new long[1]);
    }
    int r = c.guardRadius;
    return new Post(player.uuid(), servant, at.world(), at, at.blockX() - r, at.blockY() - r, at.blockZ() - r, at.blockX() + r,
        at.blockY() + r, at.blockZ() + r, new long[1]);
  }

  private void ring(PlayerRef player, MobRef sentinel, Post post) {
    Config c = getConfig();
    post.ringUntil()[0] = AdaptApi.clock().millis() + (c.ringTicks * 50L);
    FxCue cue = new FxCue(TragOulDeclarations.CUE_SENTINEL_POST, FxArgs.builder().number("radius", c.ringRadius).build());
    if (!TragoulCues.anchor(TragOulDeclarations.ANCHOR_SENTINEL, sentinel.uuid().toString(), post.anchor(), cue, c.ringTicks)) {
      fx(post.anchor(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).dustRing(SkillMaterial.TRAGOUL_IVORY, c.ringRadius, 14, 0.7F);
    }
    fx(post.anchor().add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.8F, 0.7F);
  }

  @Override
  public void onTick() {
    if (posts.isEmpty()) {
      return;
    }
    Config c = getConfig();
    long now = AdaptApi.clock().millis();
    boolean audit = now - checkedAt >= c.auditMillis;
    if (audit) {
      checkedAt = now;
    }
    for (Map.Entry<UUID, Post> entry : Map.copyOf(posts).entrySet()) {
      Post post = entry.getValue();
      MobRef sentinel = post.mob();
      PlayerRef owner = AdaptApi.platform().host().player(post.owner());
      if (!sentinel.isValid() || sentinel.isDead()) {
        forget(entry.getKey());
        continue;
      }
      if (owner == null || !owner.isOnline() || !owner.world().uid().equals(post.world().uid()) || getActiveLevel(owner) <= 0
          || (audit && settled(owner) < c.minBuildBlocks)) {
        AdaptApi.scheduler().runEntity(sentinel, () -> dismissOne(sentinel));
        continue;
      }
      AdaptApi.scheduler().runEntity(sentinel, () -> hold(owner, sentinel, post, now));
    }
  }

  /** The sentinel never leaves its guard area: out of it, it goes back to its post, and it drops a target beyond it. */
  private void hold(PlayerRef owner, MobRef sentinel, Post post, long now) {
    LivingRef target = sentinel.target();
    if (target != null && !post.holds(target.location())) {
      sentinel.setTarget(null);
    }
    if (!post.holds(sentinel.location())) {
      sentinel.teleport(post.anchor(), TeleportCause.PLUGIN);
    }
    if (now >= post.ringUntil()[0]) {
      ring(owner, sentinel, post);
    }
  }

  private void dismiss(UUID owner) {
    Deque<MobRef> mine = sentinels.get(owner);
    if (mine == null) {
      return;
    }
    for (MobRef sentinel : List.copyOf(mine)) {
      AdaptApi.scheduler().runEntity(sentinel, () -> dismissOne(sentinel));
    }
  }

  private void dismissOne(MobRef sentinel) {
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack != null && sentinel.isValid()) {
      pack.crumble(sentinel);
    }
    forget(sentinel);
  }

  private void forget(MobRef sentinel) {
    forget(sentinel.uuid());
  }

  private void forget(UUID id) {
    Post post = posts.remove(id);
    if (post == null) {
      return;
    }
    unpost(id);
    Deque<MobRef> mine = sentinels.get(post.owner());
    if (mine != null) {
      synchronized (mine) {
        mine.removeIf((MobRef mob) -> mob.uuid().equals(id));
      }
    }
  }

  private static void unpost(UUID id) {
    AnchorPort anchors = AnchorPort.current();
    if (anchors.available()) {
      anchors.find(TragOulDeclarations.ANCHOR_SENTINEL, id.toString()).ifPresent(Anchor::remove);
    }
  }

  @ConfigDescription("A servant raised by hand on a settled build of your own becomes a sentinel that guards that ground, never expires while you stay, and takes no servant slot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most sentinels at once at levels 1, 2 and 3; a new one sends the oldest away.", impact = "Higher values hold more ground.")
    int[] sentinelsByLevel = {1, 2, 3};
    @ConfigDoc(value = "A sentinel's maximum health as a multiple of a servant's.", impact = "Higher values make sentinels harder to kill.")
    double healthMultiplier = 2D;
    @ConfigDoc(value = "Blocks of your own placing, near you, that a build needs before a servant raised there becomes a sentinel.", impact = "Higher values ask for a bigger build.")
    int minBuildBlocks = 64;
    @ConfigDoc(value = "How long a block counts as settled once placed, in milliseconds.", impact = "Higher values keep a fresh pad from counting for longer.")
    long settleMillis = 600_000L;
    @ConfigDoc(value = "How far from you, in blocks, placed blocks count toward the build.", impact = "Higher values count a wider build.")
    double buildRadius = 12D;
    @ConfigDoc(value = "Blocks round the post a sentinel guards when no chalk rectangle holds it.", impact = "Higher values guard more ground.")
    int guardRadius = 12;
    @ConfigDoc(value = "Longest side of a chalk rectangle, in blocks, a sentinel will guard.", impact = "Higher values accept bigger rectangles.")
    int maxGuideSize = 32;
    @ConfigDoc(value = "Blocks above and below a chalk rectangle that a sentinel may stand and fight.", impact = "Higher values guard more height.")
    int guideSlack = 3;
    @ConfigDoc(value = "How often a sentinel's build is checked again, in milliseconds; below the minimum it goes.", impact = "Lower values send sentinels away sooner when the build is broken.")
    long auditMillis = 10_000L;
    @ConfigDoc(value = "Ticks one ring at a sentinel's feet lasts before it is drawn again.", impact = "Lower values redraw it more often.")
    int ringTicks = 6_000;
    @ConfigDoc(value = "Radius of the ring at a sentinel's feet, in blocks.", impact = "Higher values draw a wider ring.")
    double ringRadius = 0.7D;
  }
}
