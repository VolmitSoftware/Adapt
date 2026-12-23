package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Kinetics, first ability: a creature you knock back with a mace, a spear or Windburst that meets a
 * solid block within a moment takes impact damage of its speed times the block's heft, and is stunned. Blocks you
 * placed count at double heft.
 */
public final class WallSlam extends PairAbility<WallSlam.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double TICKS_PER_SECOND = 20D;
  private final Map<UUID, Track> tracks = playerState();
  private final Map<UUID, Long> slammed = new ConcurrentHashMap<>();

  /** A creature the player knocked back: who, when, and how fast it last moved. */
  private static final class Track {
    final UUID owner;
    final long untilMillis;
    Vec3 last = Vec3.ZERO;

    Track(UUID owner, long untilMillis) {
      this.owner = owner;
      this.untilMillis = untilMillis;
    }
  }

  /** One impact, handed to {@link #run}; {@code normal} points out of the struck face. */
  record Impact(LivingRef target, BlockRef block, Vec3 at, Vec3 normal, double speed, double heft, boolean owned) {
  }

  public WallSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    KineticsWindburst.onShockwave(getId(), (PlayerRef thrower, List<LivingRef> thrown) -> {
      for (LivingRef creature : thrown) {
        begin(thrower, creature);
      }
    });
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    tracks.clear();
    slammed.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().stunMillisByLevel, level), 2), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    if (ItemKinds.isMace(player.inventory().mainHand()) || ItemKinds.isSpear(player.inventory().mainHand())) {
      begin(player, target);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    tracks.values().removeIf((Track track) -> track.owner.equals(id));
  }

  private void begin(PlayerRef player, LivingRef target) {
    if (getActiveLevel(player) <= 0 || target.uuid().equals(player.uuid())) {
      return;
    }
    Track track = new Track(player.uuid(), System.currentTimeMillis() + getConfig().windowTicks * 50L);
    tracks.put(target.uuid(), track);
    AdaptApi.scheduler().runEntity(target, () -> sample(target, track, getConfig().windowTicks), 1);
  }

  private void sample(LivingRef target, Track track, int left) {
    if (tracks.get(target.uuid()) != track || !target.isValid()) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(track.owner);
    if (owner == null || !owner.isOnline()) {
      tracks.remove(target.uuid(), track);
      return;
    }
    Vec3 now = target.velocity();
    Vec3 fastest = now.length() >= track.last.length() ? now : track.last;
    Impact impact = fastest.length() * TICKS_PER_SECOND >= getConfig().minSpeed ? contact(target, owner, fastest) : null;
    track.last = now;
    if (impact != null) {
      tracks.remove(target.uuid(), track);
      fire(owner, target, target.location(), false, impact);
      return;
    }
    if (left > 1 && System.currentTimeMillis() <= track.untilMillis + 50L * getConfig().windowTicks) {
      AdaptApi.scheduler().runEntity(target, () -> sample(target, track, left - 1), 1);
    } else {
      tracks.remove(target.uuid(), track);
    }
  }

  /** The solid block within reach along {@code motion} from the creature's middle, with the impact's numbers. */
  private Impact contact(LivingRef target, PlayerRef owner, Vec3 motion) {
    Loc at = target.location();
    Vec3 middle = at.position().add(0D, (target.boundingBox().maxY() - target.boundingBox().minY()) / 2D, 0D);
    BlockHit hit = at.world().rayTraceBlockHit(middle, motion.normalize(), getConfig().reachBlocks, false);
    if (hit == null || !hit.block().isSolid() || hit.block().isLiquid()) {
      return null;
    }
    BlockRef block = hit.block();
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    boolean owned = mark != null && mark.owner().equals(owner.uuid());
    double heft = ArchitectBrickbat.heft(block.type()) * (owned ? getConfig().ownedHeftMultiplier : 1D);
    BlockFace face = hit.face();
    Vec3 normal = face == null ? motion.normalize().multiply(-1D) : new Vec3(face.dx(), face.dy(), face.dz());
    return new Impact(target, block, hit.position(), normal, motion.length() * TICKS_PER_SECOND, heft, owned);
  }

  @Override
  public Outcome run(BlockUse use) {
    Impact impact = context(Impact.class);
    PlayerRef player = use.player();
    if (impact == null || !impact.target().isValid() || !TargetRules.harmable(this, player, impact.target())) {
      return Outcome.MISSED;
    }
    LivingRef target = impact.target();
    long now = System.currentTimeMillis();
    Long before = slammed.get(target.uuid());
    if (before != null && now - before < getConfig().perTargetMillis) {
      return Outcome.MISSED;
    }
    boolean person = target instanceof PlayerRef;
    int level = use.level();
    double share = byLevel(getConfig().shareByLevel, level) * (person ? getConfig().playerShare : 1D);
    double cap = person ? getConfig().playerCap : byLevel(getConfig().capByLevel, level);
    double damage = Math.min(cap, impact.speed() * impact.heft() * share);
    if (damage <= 0D) {
      return Outcome.MISSED;
    }
    slammed.put(target.uuid(), now);
    if (slammed.size() > getConfig().remembered) {
      slammed.values().removeIf((Long at) -> now - at >= getConfig().perTargetMillis);
    }
    AbilityDamage.deal(target, damage, player);
    stun(target, person, byLevel(getConfig().stunMillisByLevel, level));
    addStat(player, "architect.wall-slam.slams", 1);
    BlockStateRef look = impact.block().state();
    boolean heavy = impact.heft() >= getConfig().heavyHeft;
    FxArgs args = FxArgs.builder().id("block", impact.block().type()).vector("at", impact.at()).vector("normal", impact.normal())
        .flag("heavy", heavy).flag("owned", impact.owned()).id("sound", look.breakSound()).build();
    cue(new Loc(target.world(), impact.at().x(), impact.at().y(), impact.at().z()),
        new FxCue(ArchitectDeclarations.Cues.WALL_SLAM, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(look), heavy ? 24 : 12, 0.5D)
            .sound(look.breakSound(), 0.9F, heavy ? 0.6F : 0.9F));
    return Outcome.QUIET;
  }

  private void stun(LivingRef target, boolean person, long millis) {
    if (person) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerStunTicks, getConfig().playerStunAmplifier));
      return;
    }
    if (TargetRules.isBoss(target)) {
      return;
    }
    ChronosRoot.root(target, (int) Math.max(1L, millis / 50L), getConfig().stunAmplifier);
  }

  @ConfigDescription("A creature knocked into a block takes impact damage and is stunned; your own blocks hit twice as hard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of speed times heft dealt at levels 1, 2 and 3.", impact = "Higher values crush harder.")
    double[] shareByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most impact damage at levels 1, 2 and 3.", impact = "Higher values lift the ceiling.")
    double[] capByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Stun on a mob at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold it longer.")
    long[] stunMillisByLevel = {750L, 1_000L, 1_250L};
    @ConfigDoc(value = "Slowness amplifier of the stun on a mob; 4 is Slowness V.", impact = "Higher values slow it more where it still moves.")
    int stunAmplifier = 4;
    @ConfigDoc(value = "Heft multiplier for a block you placed.", impact = "Higher values reward your own walls more.")
    double ownedHeftMultiplier = 2D;
    @ConfigDoc(value = "Share of the damage a player takes.", impact = "Higher values hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most damage a player takes.", impact = "Higher values hurt players more.")
    double playerCap = 6D;
    @ConfigDoc(value = "Slowness ticks on a player.", impact = "Higher values hold a player longer.")
    int playerStunTicks = 10;
    @ConfigDoc(value = "Slowness amplifier on a player; 1 is Slowness II.", impact = "Higher values slow a player more.")
    int playerStunAmplifier = 1;
    @ConfigDoc(value = "Time one creature must wait before it can be slammed again, in milliseconds.", impact = "Lower values slam it more often.")
    long perTargetMillis = 1_000L;
    @ConfigDoc(value = "Ticks after your hit in which a block counts as an impact.", impact = "Higher values catch later impacts.")
    int windowTicks = 12;
    @ConfigDoc(value = "How near a block must be along the motion to count, in blocks.", impact = "Higher values count near misses.")
    double reachBlocks = 0.6D;
    @ConfigDoc(value = "Least speed that counts as an impact, in blocks a second.", impact = "Lower values slam on gentle shoves.")
    double minSpeed = 3D;
    @ConfigDoc(value = "Block heft from which the impact adds a low thud.", impact = "Lower values thud on lighter blocks.")
    double heavyHeft = 3.5D;
    @ConfigDoc(value = "Most creatures remembered as recently slammed.", impact = "Rarely needs changing.")
    int remembered = 256;
  }
}
