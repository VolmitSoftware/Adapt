package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.taming.TameBonds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Axes, first ability: riding a mount you own, an axe swing cleaves both of the mount's flanks instead
 * of Sundering Cleave's forward cone, and the mount's speed adds to the swing and every flank hit.
 */
public final class Outrider extends PairAbility<Outrider.Config> {
  private static final int SAMPLES = 5;
  private static final double TICKS_PER_SECOND = 20D;
  private static final double FLANK_HEIGHT = 2.5D;

  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final Map<UUID, Pace> paces = playerState();
  private final Map<UUID, Swing> swings = playerState();

  public Outrider(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    requires(SunderingCleave.ID);
    setInterval(50);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().flankLengthByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().speedCapByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    arc.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    arc.prune(System.currentTimeMillis());
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> sample(player));
      }
    }
  }

  private void sample(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !(player.vehicle() instanceof LivingRef mount) || !ownsMount(player, mount)) {
      paces.remove(player.uuid());
      return;
    }
    paces.computeIfAbsent(player.uuid(), (UUID id) -> new Pace()).add(flatSpeed(mount));
  }

  /** A horse, donkey, mule, camel or strider the player rides and owns: their bonded mount or one tamed by them. */
  static boolean ownsMount(PlayerRef player, LivingRef mount) {
    return TameBonds.bondedTo(player, mount) || TameBonds.bondable(player, mount);
  }

  /** The mount's speed in blocks per second, averaged over the last few ticks with the current reading. */
  double speed(PlayerRef player, LivingRef mount) {
    Pace pace = paces.get(player.uuid());
    double now = flatSpeed(mount);
    return pace == null ? now : pace.average(now);
  }

  /** Damage the mount's speed adds, as a share of the swing, capped by level. */
  double speedBonus(double blocksPerSecond, int level) {
    double over = Math.max(0D, blocksPerSecond - getConfig().speedFloorBps);
    return Math.min(byLevel(getConfig().speedCapByLevel, level), over * getConfig().speedBonusPerBps);
  }

  private static double flatSpeed(LivingRef mount) {
    return mount.velocity().withY(0D).length() * TICKS_PER_SECOND;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !(player.vehicle() instanceof LivingRef mount) || mount.uuid().equals(target.uuid())
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !ownsMount(player, mount)) {
      return;
    }
    fire(player, target, mount.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (swings.isEmpty() || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Swing swing = swings.remove(player.uuid());
    if (swing == null || swing.hit() != e || e.isCancelled()) {
      return;
    }
    cleave(player, swing, e.damage());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    SunderingCleave cleave = owned(SunderingCleave.ID, SunderingCleave.class);
    PlayerRef player = use.player();
    if (hit == null || cleave == null || !(use.target() instanceof LivingRef primary)
        || !(player.vehicle() instanceof LivingRef mount)) {
      return Outcome.MISSED;
    }
    double bonus = speedBonus(speed(player, mount), use.level());
    if (bonus > 0D) {
      hit.setDamage(hit.damage() * (1D + bonus));
    }
    cleave.suppressArc(player);
    swings.put(player.uuid(), new Swing(hit, cleave, primary, mount, use.level(), bonus > 0D));
    return Outcome.QUIET;
  }

  /** Strikes both flanks of the mount with the swing's final damage, after every other handler has had its say. */
  private void cleave(PlayerRef player, Swing swing, double damage) {
    Config config = getConfig();
    LivingRef mount = swing.mount();
    Loc at = mount.location();
    Vec3 forward = Vec3.fromRotation(at.yaw(), 0F).withY(0D).normalize();
    Vec3 right = forward.cross(Vec3.UP).normalize();
    double length = byLevel(config.flankLengthByLevel, swing.level());
    double share = byLevel(config.shareByLevel, swing.level());
    if (swing.gallop()) {
      knock(swing.primary(), side(at, right, swing.primary()) >= 0D ? right : right.multiply(-1D));
    }
    long now = System.currentTimeMillis();
    int[] hits = new int[2];
    for (int side = 0; side < 2; side++) {
      Vec3 out = side == 0 ? right.multiply(-1D) : right;
      for (LivingRef target : flank(player, swing, at, forward, out, length)) {
        double dealt = damage * share * (target instanceof PlayerRef ? config.playerShare : 1D);
        arc.strike(target, player, dealt, now, (LivingRef struck) -> {
          swing.cleave().shred(player, struck, 1);
          if (swing.gallop()) {
            knock(struck, out);
          }
        });
        hits[side]++;
      }
    }
    int total = hits[0] + hits[1];
    if (total > 0) {
      AdaptApi.scheduler().runEntity(player, () -> damageHand(player, config.durabilityCost));
      addStat(player, "taming.outrider.flank-hits", total);
    }
    cue(at.add(0D, mount.height() * 0.5D, 0D), new FxCue(TamingDeclarations.CUE_OUTRIDER, FxArgs.builder().vector("direction", forward)
            .number("reach", length).integer("left", hits[0]).integer("right", hits[1]).flag("gallop", swing.gallop())
            .build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          Vec3 reach = right.multiply(length);
          fallback.trail(Particles.SWEEP_ATTACK, reach.x(), 0D, reach.z(), length, (int) Math.ceil(length))
              .trail(Particles.SWEEP_ATTACK, -reach.x(), 0D, -reach.z(), length, (int) Math.ceil(length))
              .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 0.85F, Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.4F, 1.1F);
          if (swing.gallop()) {
            fallback.sound(Sounds.ENTITY_HORSE_GALLOP, 0.4F, 1F);
          }
        });
  }

  /** Up to the per-side cap of creatures beside the mount on the {@code out} side, nearest first. */
  private List<LivingRef> flank(PlayerRef player, Swing swing, Loc at, Vec3 forward, Vec3 out, double length) {
    Config config = getConfig();
    double half = config.flankWidth * 0.5D;
    Vec3 center = at.position().add(out.multiply(length * 0.5D));
    double reach = (length * 0.5D) + half;
    boolean players = swing.cleave().preferenceEnabled(player, AxePreferences.PLAYERS);
    boolean ignorePassive = swing.cleave().ignoresPassive(player);
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : at.world().entitiesIn(Box.around(center.add(0D, FLANK_HEIGHT * 0.5D, 0D), reach, FLANK_HEIGHT, reach),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef target = (LivingRef) entity;
      Vec3 offset = target.location().position().subtract(at.position());
      double lateral = offset.dot(out);
      if (lateral <= 0D || lateral > length || Math.abs(offset.dot(forward)) > half
          || spared(player, swing, target, players, ignorePassive)) {
        continue;
      }
      found.add(target);
    }
    found.sort(Comparator.comparingDouble((LivingRef target) -> target.location().distanceSquared(at)));
    return found.size() > config.maxPerSide ? found.subList(0, config.maxPerSide) : found;
  }

  /** True when {@code target} must be skipped: the rider, the mount, the swing's target, any pet, or a protected creature. */
  private boolean spared(PlayerRef player, Swing swing, LivingRef target, boolean players, boolean ignorePassive) {
    return target.uuid().equals(player.uuid()) || target.uuid().equals(swing.mount().uuid())
        || target.uuid().equals(swing.primary().uuid()) || target.isDead() || target.has(EntityTrait.ARMOR_STAND)
        || target.tameOwner() != null || (target instanceof PlayerRef && !players)
        || !AdaptationDamageTargets.allows(target, ignorePassive) || !TargetRules.harmable(this, player, target);
  }

  private static double side(Loc at, Vec3 right, LivingRef target) {
    return target.location().position().subtract(at.position()).dot(right);
  }

  private void knock(LivingRef target, Vec3 out) {
    AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(target.velocity()
        .add(out.multiply(getConfig().gallopKnockback)).withY(getConfig().gallopLift)));
  }

  private record Swing(EntityDamageByEntityEvent hit, SunderingCleave cleave, LivingRef primary, LivingRef mount,
                       int level, boolean gallop) {
  }

  /** The mount's last few speed readings, oldest dropped first. */
  private static final class Pace {
    private final double[] readings = new double[SAMPLES];
    private int count;
    private int next;

    synchronized void add(double speed) {
      readings[next] = speed;
      next = (next + 1) % SAMPLES;
      count = Math.min(SAMPLES, count + 1);
    }

    synchronized double average(double now) {
      double sum = now;
      for (int i = 0; i < count; i++) {
        sum += readings[i];
      }
      return sum / (count + 1);
    }
  }

  @ConfigDescription("Riding a mount you own, axe swings cleave both of its flanks, harder the faster it runs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far each flank cut reaches out from the mount, in blocks, at levels 1, 2 and 3.", impact = "Higher values hit creatures farther to the side.")
    double[] flankLengthByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How wide each flank cut is along the mount's length, in blocks.", impact = "Higher values catch creatures a little ahead of or behind the mount.")
    double flankWidth = 3D;
    @ConfigDoc(value = "Share of the swing's damage each flank hit deals, at levels 1, 2 and 3. 1.0 is the full swing.", impact = "Higher values make the flanks hit harder.")
    double[] shareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Damage added per block per second the mount runs above the floor speed, as a share of the swing.", impact = "Higher values reward speed sooner.")
    double speedBonusPerBps = 0.12D;
    @ConfigDoc(value = "Mount speed in blocks per second below which speed adds nothing.", impact = "Lower values let a trot count.")
    double speedFloorBps = 4D;
    @ConfigDoc(value = "Most damage speed adds, as a share of the swing, at levels 1, 2 and 3.", impact = "Higher values make a gallop hit much harder.")
    double[] speedCapByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Most creatures struck on each flank.", impact = "Higher values cut through denser lines.")
    int maxPerSide = 8;
    @ConfigDoc(value = "Share of the flank damage a player takes.", impact = "Higher values make the flanks stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Axe durability a swing costs when its flanks hit anything.", impact = "Higher values wear the axe faster.")
    int durabilityCost = 1;
    @ConfigDoc(value = "Sideways push on creatures struck at a gallop, in blocks per tick.", impact = "Higher values throw them farther off the mount's path.")
    double gallopKnockback = 0.8D;
    @ConfigDoc(value = "Upward push on creatures struck at a gallop, in blocks per tick.", impact = "Higher values lift them more as they are thrown aside.")
    double gallopLift = 0.25D;
  }
}
