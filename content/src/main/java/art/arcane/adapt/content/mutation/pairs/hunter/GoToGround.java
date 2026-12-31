package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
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

/**
 * Hunter leading Excavation, first ability: sneak-dig the block under your feet with a shovel while a hostile has
 * targeted you, and the earth swallows you instead of Landshaper's shaft. Mobs lose you and Blood Frenzy's
 * regeneration runs a level stronger while the ground is closed over you. Jumping or running out the clock bursts the
 * ground open, throws creatures nearby up, and makes your next hit an ambush.
 */
public final class GoToGround extends PairAbility<GoToGround.Config> {
  private static final String TERRAIN_KEY = "hunter-excavation-go-to-ground";
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, TERRAIN_KEY);
  private final Map<UUID, Dive> dives = playerState();
  private final Map<UUID, Long> hunted = playerState();
  private final Map<UUID, Long> ambushes = playerState();

  public GoToGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(Landshaper.ID, BloodFrenzy.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Dive dive : List.copyOf(dives.values())) {
      surface(dive, false);
    }
    dives.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.underTicksByLevel, level) * 50L, 0), 1);
    statLore(v, byLevel(c.ambushStacksByLevel, level), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Remembers the last time a hostile took the player as its target. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && e.entity() instanceof MobRef mob && mob.has(EntityTrait.ENEMY)) {
      hunted.put(player.uuid(), AdaptApi.clock().tick());
    }
  }

  /** Sneak-digging soft ground under your own feet while hunted dives instead of sinking the shaft. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || getActiveLevel(player) <= 0 || !player.isSneaking() || dives.containsKey(player.uuid())) {
      return;
    }
    BlockRef under = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    if (!sameBlock(under, e.block()) || !Landshaper.isSoft(player, under) || !hunted(player) || !readyToFire(player)) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  /** A player who jumps under the ground comes up through it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    Dive dive = dives.get(e.player().uuid());
    if (dive != null && AdaptApi.clock().tick() - dive.start >= getConfig().minUnderTicks) {
      surface(dive, true);
    }
  }

  /** A player who leaves while under is put back on the surface before they are saved. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    Dive dive = dives.get(e.player().uuid());
    if (dive != null) {
      surface(dive, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Dive dive = dives.remove(e.player().uuid());
    if (dive != null) {
      dive.close();
    }
  }

  /** The first melee hit inside the ambush window lands as an unseen blow with extra Apex Predator stacks. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.causingEntity() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    Long until = ambushes.get(player.uuid());
    if (until == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (AdaptApi.clock().tick() >= until || level <= 0) {
      ambushes.remove(player.uuid(), until);
      return;
    }
    if (!TargetRules.harmable(this, player, victim) || !ambushes.remove(player.uuid(), until)) {
      return;
    }
    HunterRamp.raise(player, victim, byLevel(getConfig().ambushStacksByLevel, level));
    HunterTrophies.markPrecise(player, victim, System.currentTimeMillis() + getConfig().preciseMillis);
    addStat(player, "hunter.go-to-ground.ambushes", 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef upper = feet.relative(BlockFace.DOWN);
    BlockRef lower = upper.relative(BlockFace.DOWN);
    if (!feet.isAir() || !Landshaper.isSoft(player, lower) || !lower.relative(BlockFace.DOWN).isSolid()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int ticks = byLevel(c.underTicksByLevel, level);
    int life = ticks + c.closeGraceTicks;
    Id soil = upper.type();
    BlockStateRef lidState = upper.state();
    Loc surface = player.location();
    Dive dive = new Dive(player, surface, feet, soil, AdaptApi.clock().tick());
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(true, true, 0, false, true, (BlockRef broken) -> surface(dive, true));
    dive.pit = terrain.dig(player, List.of(upper, lower), life, rules);
    if (dive.pit == null) {
      return Outcome.MISSED;
    }
    player.teleport(surface.add(0D, -2D, 0D), TeleportCause.PLUGIN);
    dive.lid = terrain.place(player, List.of(new TemporaryTerrain.BlockChange(feet, lidState)), life, rules);
    if (dive.lid == null) {
      player.teleport(surface, TeleportCause.PLUGIN);
      dive.close();
      return Outcome.MISSED;
    }
    dives.put(player.uuid(), dive);
    shakeOff(player);
    heal(player, ticks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cueSink(player, surface, soil);
    AdaptApi.scheduler().runAt(surface, () -> {
      if (dives.get(player.uuid()) == dive) {
        surface(dive, true);
      }
    }, ticks);
    addStat(player, "hunter.go-to-ground.dives", 1);
    return Outcome.QUIET;
  }

  /**
   * Opens the ground over a dive: the lid goes first so nothing fills the player's cell, the player is set on the
   * surface, then the pit closes. A burst follows only when the player came up on purpose.
   */
  private void surface(Dive dive, boolean burst) {
    if (!dives.remove(dive.player.uuid(), dive)) {
      return;
    }
    dive.close();
    PlayerRef player = dive.player;
    if (player.isOnline() && !player.isDead() && dive.holds(player)) {
      player.teleport(dive.surface, TeleportCause.PLUGIN);
    }
    if (burst && player.isOnline() && !player.isDead()) {
      burst(player, dive);
    }
  }

  private void burst(PlayerRef player, Dive dive) {
    Config c = getConfig();
    double radius = c.burstRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(player.uuid()) && !(living instanceof PlayerRef)
          && TargetRules.movable(player, living) && TargetRules.harmable(this, player, living)) {
        Vec3 push = living.velocity();
        living.setVelocity(new Vec3(push.x(), c.burstLift, push.z()));
      }
    }
    ambushes.put(player.uuid(), AdaptApi.clock().tick() + c.ambushTicks);
    cueBurst(player, dive.surface, dive.soil, radius);
  }

  /** Lifts the frenzy's regeneration one level, or starts its own when no frenzy regeneration runs. */
  private void heal(PlayerRef player, int ticks) {
    if (!HunterKit.boost(player, HunterKit.REGENERATION, getConfig().regenExtraLevels, 1D, 0)) {
      player.addEffect(EffectInstance.of(HunterKit.REGENERATION, ticks, getConfig().regenExtraLevels));
    }
  }

  private void shakeOff(PlayerRef player) {
    double radius = getConfig().shakeRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          LoseTarget.drop(mob);
        }
      }
    }
  }

  /** A hostile took the player as its target within the window, or one is on them now. */
  private boolean hunted(PlayerRef player) {
    Long last = hunted.get(player.uuid());
    if (last != null && AdaptApi.clock().tick() - last <= getConfig().huntedTicks) {
      return true;
    }
    double radius = getConfig().shakeRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && mob.has(EntityTrait.ENEMY) && mob.target() != null
          && mob.target().uuid().equals(player.uuid())) {
        return true;
      }
    }
    return false;
  }

  private static boolean sameBlock(BlockRef a, BlockRef b) {
    return a.x() == b.x() && a.y() == b.y() && a.z() == b.z() && a.world().uid().equals(b.world().uid());
  }

  private void cueSink(PlayerRef player, Loc surface, Id soil) {
    cue(surface, new FxCue(HunterPairCues.GO_TO_GROUND, FxArgs.builder().id("block", soil).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(soil)), 10, 0D, 0.1D, 0D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.8F));
  }

  private void cueBurst(PlayerRef player, Loc surface, Id soil, double radius) {
    cue(surface, new FxCue(HunterPairCues.GO_TO_GROUND_BURST, FxArgs.builder().id("block", soil).number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(soil)), 24, 0D, 0.2D, 0D, radius * 0.4D, 0.15D)
            .ring(Particles.POOF, radius * 0.7D, 10, 0.1D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 1F, 0.7F));
  }

  /** One dive: who went under, where the surface was, and the two leases that hold the earth open and shut. */
  private static final class Dive {
    private final PlayerRef player;
    private final Loc surface;
    private final BlockRef feet;
    private final Id soil;
    private final long start;
    private volatile TemporaryTerrain.@Nullable Lease pit;
    private volatile TemporaryTerrain.@Nullable Lease lid;

    private Dive(PlayerRef player, Loc surface, BlockRef feet, Id soil, long start) {
      this.player = player;
      this.surface = surface;
      this.feet = feet;
      this.soil = soil;
      this.start = start;
    }

    /** The lid comes off first so the restored cells never fill a cell the player stands in. */
    private void close() {
      TemporaryTerrain.Lease top = lid;
      lid = null;
      if (top != null) {
        top.release();
      }
      TemporaryTerrain.Lease hole = pit;
      pit = null;
      if (hole != null) {
        hole.release();
      }
    }

    private boolean holds(PlayerRef who) {
      Loc at = who.location();
      return at.world() != null && at.world().uid().equals(feet.world().uid()) && at.blockX() == feet.x()
          && at.blockZ() == feet.z() && at.blockY() < feet.y();
    }
  }

  @ConfigDescription("Sneak-dig the ground under you while hunted to sink out of sight; mobs lose you, you heal faster and you come up ready to ambush.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the ground stays closed over you at levels 1, 2 and 3, in ticks.", impact = "Higher values hide you longer.")
    int[] underTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Apex Predator stacks your first hit after coming up adds at levels 1, 2 and 3.", impact = "Higher values open the ambush further up the ramp.")
    int[] ambushStacksByLevel = {4, 5, 6};
    @ConfigDoc(value = "How long after a hostile targets you that you may still dive, in ticks.", impact = "Higher values let you dive later after a mob loses interest.")
    long huntedTicks = 100L;
    @ConfigDoc(value = "How far around you hunting mobs lose you, in blocks.", impact = "Higher values shake off mobs farther away.")
    double shakeRadius = 24D;
    @ConfigDoc(value = "Levels added to your regeneration while you are under.", impact = "Higher values heal faster underground.")
    int regenExtraLevels = 1;
    @ConfigDoc(value = "Ticks you must spend under before a jump brings you up.", impact = "Higher values stop an accidental jump from ending the dive.")
    int minUnderTicks = 10;
    @ConfigDoc(value = "Extra ticks the earth is held beyond your time under, as a safety margin.", impact = "Higher values keep the ground held longer if the timer is late.")
    int closeGraceTicks = 20;
    @ConfigDoc(value = "How far from where you surface creatures are thrown up, in blocks.", impact = "Higher values catch more creatures in the burst.")
    double burstRadius = 3D;
    @ConfigDoc(value = "Upward speed the burst gives creatures.", impact = "Higher values throw them higher.")
    double burstLift = 0.6D;
    @ConfigDoc(value = "How long after coming up your next hit counts as the ambush, in ticks.", impact = "Higher values give more time to land it.")
    int ambushTicks = 60;
    @ConfigDoc(value = "How long a kill by the ambush hit counts as precise, in milliseconds.", impact = "Higher values forgive a slower kill.")
    long preciseMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
