package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Hunter, second ability: a creature ramped to the Apex Predator threshold is tethered by ivy to the
 * spot it was caught. Past the tether's length it is pulled back and slowed; it cannot teleport while held. Bosses and
 * fliers only glow for the owner; players get a short Slowness and glow, never a tether.
 */
public final class LeashIvy extends PairAbility<LeashIvy.Config> {
  static final String CUE = "leash_ivy";
  static final String STAT_TETHERS = "herbalism.leash-ivy.tethers";
  static final String STAT_YANKS = "herbalism.leash-ivy.yanks";
  static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/herbalism_leash_ivy"), 335);
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id TUFT = Id.minecraft("cave_vines_plant");
  private static final Id BIND_SOUND = Id.minecraft("block.vine.place");
  private static final Id END_SOUND = Id.minecraft("block.vine.break");
  private static final Vec3 PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final double RIG_REACH = 32D;
  private final Map<UUID, Tether> byOwner = new ConcurrentHashMap<>();
  private final Map<UUID, Tether> byQuarry = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastCaught = new ConcurrentHashMap<>();
  private Subscription stacks = Subscription.NONE;

  public LeashIvy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("vine"));
    requires(ApexPredator.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    stacks = ApexPredator.onStacks((PlayerRef owner, LivingRef target, int count) -> {
      if (count >= getConfig().stackThreshold && holds(owner) && !byQuarry.containsKey(target.uuid())
          && ready(target)) {
        fire(owner, target, target.location(), false, new Caught(target));
      }
    });
  }

  @Override
  public void unregister() {
    stacks.cancel();
    for (Tether tether : List.copyOf(byOwner.values())) {
      tether.end(false);
    }
    lastCaught.clear();
    super.unregister();
  }

  private boolean holds(PlayerRef player) {
    return usable() && getActiveLevel(player) > 0 && requirementsMet(player);
  }

  private boolean ready(LivingRef target) {
    Long last = lastCaught.get(target.uuid());
    return last == null || AdaptApi.clock().millis() - last >= getConfig().perMobGapMillis;
  }

  private record Caught(LivingRef target) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Caught caught = context(Caught.class);
    if (caught == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    LivingRef target = caught.target();
    if (target.isDead() || !TargetRules.harmable(this, owner, target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    lastCaught.values().removeIf((Long at) -> AdaptApi.clock().millis() - at >= c.perMobGapMillis);
    lastCaught.put(target.uuid(), AdaptApi.clock().millis());
    if (target instanceof PlayerRef rival) {
      rival.addEffect(EffectInstance.of(SLOWNESS, c.playerTicks, 0).withParticles(true));
      ViewerGlowPort.current().setFor(LAYER, rival, owner, SkillMaterial.HERBALISM_LEAF, c.playerTicks);
      return Outcome.QUIET;
    }
    int ticks = byLevel(c.ticksByLevel, use.level());
    ViewerGlowPort.current().setFor(LAYER, target, owner, SkillMaterial.HERBALISM_LEAF, ticks);
    if (glowOnly(target) || !TargetRules.movable(owner, target)) {
      return Outcome.QUIET;
    }
    Tether old = byOwner.get(owner.uuid());
    if (old != null) {
      old.end(true);
    }
    Tether tether = new Tether(owner, target, target.location(), byLevel(c.radiusByLevel, use.level()), ticks);
    byOwner.put(owner.uuid(), tether);
    byQuarry.put(target.uuid(), tether);
    tether.start();
    addStat(owner, STAT_TETHERS, 1);
    return Outcome.QUIET;
  }

  private boolean glowOnly(LivingRef target) {
    if (TargetRules.isBoss(target)) {
      return true;
    }
    for (String type : getConfig().glowOnlyTypes) {
      if (type.equals(target.type().toString())) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityTeleportEvent e) {
    if (byQuarry.containsKey(e.entity().uuid())) {
      e.setCancelled(true);
    }
  }

  /** A swing at the vine tuft, by anyone and with anything, ends the tether. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (byOwner.isEmpty() || (e.action() != InteractAction.LEFT_CLICK_BLOCK && e.action() != InteractAction.LEFT_CLICK_AIR)) {
      return;
    }
    Loc eye = e.player().eyeLocation();
    for (Tether tether : List.copyOf(byOwner.values())) {
      if (tether.struck(e, eye)) {
        tether.end(true);
      }
    }
  }

  /** One held quarry: an anchor that never moves, checked each tick until its time runs out. */
  private final class Tether {
    private final PlayerRef owner;
    private final LivingRef quarry;
    private final Loc anchor;
    private final double radius;
    private final int ticks;
    private volatile @Nullable TaskHandle task;
    private @Nullable DisplayRig rig;
    private int age;

    private Tether(PlayerRef owner, LivingRef quarry, Loc anchor, double radius, int ticks) {
      this.owner = owner;
      this.quarry = quarry;
      this.anchor = anchor;
      this.radius = radius;
      this.ticks = ticks;
    }

    private void start() {
      task = AdaptApi.scheduler().repeatEntity(quarry, this::tick, 1L, 1L, () -> end(false));
      FxArgs args = FxArgs.builder().entity("quarry", quarry.uuid()).integer("ticks", ticks)
          .number("radius", radius).build();
      Vec3 offset = quarry.location().add(0D, quarry.height() * 0.5D, 0D).position().subtract(anchor.position());
      HerbalismFidelity.cue(LeashIvy.this, anchor, CUE, args, FxPriority.COMBAT, FxKind.FUNCTIONAL, owner,
          (FxEmitter emitter) -> emitter
              .line(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), offset.x(), offset.y(), offset.z(), 8)
              .sound(BIND_SOUND, 0.7F, 1.0F));
      rig = DisplayRig.open(LeashIvy.this, anchor, RIG_REACH, ticks + 2, FxKind.FUNCTIONAL, owner,
          DisplayRig::fallbackViewer);
      if (rig != null) {
        rig.block(TUFT, DisplayRig.pinned(new Vec3(-0.45D, 0D, -0.45D), Quat.IDENTITY, new Vec3(0.9D, 0.9D, 0.9D), PIVOT),
            null);
        rig.reveal();
      }
    }

    private void tick() {
      age++;
      if (age > ticks || !quarry.isValid() || quarry.isDead() || !owner.isOnline()
          || quarry.location().world() != anchor.world()) {
        end(age > ticks);
        return;
      }
      Loc at = quarry.location();
      if (at.distanceSquared(anchor) <= radius * radius) {
        return;
      }
      Config c = getConfig();
      Vec3 back = anchor.position().subtract(at.position()).normalize().multiply(c.yankSpeed);
      quarry.setVelocity(new Vec3(back.x(), Math.max(quarry.velocity().y(), back.y()), back.z()));
      quarry.addEffect(EffectInstance.of(SLOWNESS, c.edgeSlowTicks, c.edgeSlowAmplifier));
      addStat(owner, STAT_YANKS, 1);
    }

    private boolean struck(PlayerInteractEvent e, Loc eye) {
      Config c = getConfig();
      if (eye.world() != anchor.world() || eye.distanceSquared(anchor) > c.tuftReach * c.tuftReach) {
        return false;
      }
      if (e.hasBlock()) {
        BlockPos clicked = e.clickedBlock().pos();
        BlockPos feet = anchor.position().toBlockPos();
        if (clicked.equals(feet) || clicked.equals(anchor.add(0D, -1D, 0D).position().toBlockPos())) {
          return true;
        }
      }
      Vec3 tuft = anchor.position().add(0D, 0.45D, 0D);
      Vec3 reach = eye.position().add(eye.direction().normalize().multiply(c.tuftReach));
      return tuft.distanceToSegment(eye.position(), reach) <= c.tuftHitRadius;
    }

    private void end(boolean sound) {
      if (!byOwner.remove(owner.uuid(), this)) {
        return;
      }
      byQuarry.remove(quarry.uuid(), this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      DisplayRig shown = rig;
      if (shown != null) {
        shown.close();
      }
      ViewerGlowPort.current().unset(LAYER, quarry, owner);
      if (sound) {
        HerbalismFidelity.cue(LeashIvy.this, anchor, CUE, FxArgs.builder().flag("end", true).integer("ticks",
                getConfig().endTicks).build(), FxPriority.COMBAT, FxKind.FUNCTIONAL, owner,
            (FxEmitter emitter) -> emitter.sound(END_SOUND, 0.7F, 1.0F));
      }
    }
  }

  @ConfigDescription("A creature you ramp to 3 Apex Predator stacks is tethered by ivy to where it was caught.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a tethered creature may stray from the anchor at levels 1, 2 and 3, in blocks.", impact = "Lower values hold quarry closer.")
    double[] radiusByLevel = {8D, 7D, 6D};
    @ConfigDoc(value = "How long the tether lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values hold quarry longer.")
    int[] ticksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Apex Predator stacks on one creature that set the tether.", impact = "Lower values tether sooner.")
    int stackThreshold = 3;
    @ConfigDoc(value = "Shortest gap before the same creature can be caught again, in milliseconds.", impact = "Lower values let one creature be tethered again sooner.")
    long perMobGapMillis = 20_000L;
    @ConfigDoc(value = "Speed of the pull back toward the anchor at the tether's edge, in blocks per tick.", impact = "Higher values yank quarry back harder.")
    double yankSpeed = 0.5D;
    @ConfigDoc(value = "Length of the Slowness at the tether's edge, in ticks.", impact = "Higher values slow quarry longer after each pull.")
    int edgeSlowTicks = 20;
    @ConfigDoc(value = "Amplifier of the Slowness at the tether's edge, 1 for Slowness II.", impact = "Higher values slow quarry harder.")
    int edgeSlowAmplifier = 1;
    @ConfigDoc(value = "Length of the Slowness I and glow a ramped player gets, in ticks.", impact = "Higher values keep players slowed and marked longer.")
    int playerTicks = 60;
    @ConfigDoc(value = "Creature types that only glow and are never tethered.", impact = "Add a type to keep it from being tethered.")
    String[] glowOnlyTypes = {"minecraft:phantom", "minecraft:ghast", "minecraft:blaze"};
    @ConfigDoc(value = "How far from the tuft a swing can reach it, in blocks.", impact = "Higher values let the tuft be broken from farther away.")
    double tuftReach = 4.5D;
    @ConfigDoc(value = "How close a swing must pass to the tuft's centre to hit it, in blocks.", impact = "Higher values make the tuft easier to hit.")
    double tuftHitRadius = 0.6D;
    @ConfigDoc(value = "Ticks the tuft takes to wither when the tether ends.", impact = "Higher values leave the falling leaves up longer.")
    int endTicks = 10;
  }
}
