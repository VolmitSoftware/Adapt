package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Herbalism, first ability: a harmful splash or cloud you brewed that catches a flying creature grows
 * ivy up from the ground below it. The ivy drags the creature down, holds it there and gives it the brew's lasting
 * effects at a longer length. Bosses are never dragged; a player in the air is only slowed.
 */
public final class StranglingIvy extends PairAbility<StranglingIvy.Config> {
  private static final Id VINE = Id.minecraft("cave_vines_plant");
  private static final Id BEE = Id.minecraft("bee");
  private static final Id GHAST = Id.minecraft("ghast");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Vec3 PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final double RIG_REACH = 32D;
  private static final long TALLY_LIFE_TICKS = 2400L;
  private final Map<UUID, Grip> grips = new ConcurrentHashMap<>();
  private final Map<UUID, Tally> clouds = new ConcurrentHashMap<>();

  public StranglingIvy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("vine"));
  }

  @Override
  public void unregister() {
    for (Grip grip : List.copyOf(grips.values())) {
      grip.end();
    }
    grips.clear();
    clouds.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<LivingRef> hits = BrewHits.harmfulHits(this, e);
    if (!hits.isEmpty()) {
      fire(thrower, null, e.potion().location(), false, new Burst(hits, e.effects(), e.potion().location(), null));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!(e.source() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<LivingRef> hits = BrewHits.harmfulHits(this, e);
    if (!hits.isEmpty()) {
      fire(thrower, null, e.cloud().location(), false,
          new Burst(hits, lasting(e), e.cloud().location(), e.cloud().uuid()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Burst burst = context(Burst.class);
    if (burst == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().tick();
    clouds.values().removeIf((Tally old) -> old.at + TALLY_LIFE_TICKS < now);
    Tally tally = burst.cloud() == null ? new Tally(now) : clouds.computeIfAbsent(burst.cloud(), (UUID ignored) -> new Tally(now));
    int cap = byLevel(getConfig().maxPerThrowByLevel, use.level());
    List<LivingRef> hits = new ArrayList<>(burst.hits());
    hits.sort(Comparator.comparingDouble((LivingRef hit) -> hit.location().distanceSquared(burst.at())));
    int seized = 0;
    for (LivingRef hit : hits) {
      if (tally.taken.size() >= cap) {
        break;
      }
      if (tally.taken.contains(hit.uuid()) || grips.containsKey(hit.uuid())) {
        continue;
      }
      if (hit instanceof PlayerRef target ? slow(target) : seize(player, hit, burst, use.level())) {
        tally.taken.add(hit.uuid());
        seized++;
      }
    }
    if (seized > 0) {
      addStat(player, "brewing.strangling-ivy.grounded", seized);
    }
    return seized > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /** A player in the air is not pulled: their speed halves once and Slowness I follows. */
  private boolean slow(PlayerRef target) {
    if (!target.isGliding() && !open(target)) {
      return false;
    }
    Vec3 velocity = target.velocity();
    target.setVelocity(velocity.multiply(getConfig().playerSpeedShare));
    target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlownessTicks, 0).withParticles(true));
    return true;
  }

  private boolean seize(PlayerRef player, LivingRef creature, Burst burst, int level) {
    if (!flier(creature) || TargetRules.isBoss(creature) || !TargetRules.movable(player, creature)) {
      return false;
    }
    BlockRef anchor = anchor(creature, byLevel(getConfig().reachByLevel, level));
    if (anchor == null || !canBlockPlace(player, anchor.location())) {
      return false;
    }
    Loc feet = creature.location();
    double rest = anchor.y() + (GHAST.equals(creature.type()) ? getConfig().ghastHover : 1D);
    Loc dest = feet.withY(rest);
    if (!SafeTeleport.admits(this, player, creature, dest)) {
      return false;
    }
    int holdTicks = (int) Math.max(1L, byLevel(getConfig().holdMillisByLevel, level) / 50L);
    Config c = getConfig();
    int total = c.climbTicks + c.dragTicks + holdTicks;
    if (!Roots.apply(this, creature, total, player, 0D)) {
      return false;
    }
    List<EffectInstance> stretched = new ArrayList<>();
    for (EffectInstance effect : burst.effects()) {
      if (!Brews.instant(effect.type())) {
        stretched.add(Brews.stretched(effect, c.lastingStretch));
      }
    }
    if (!stretched.isEmpty()) {
      Brews.dose(this, player, creature, stretched);
    }
    Grip grip = new Grip(player, creature, feet, dest, holdTicks);
    grips.put(creature.uuid(), grip);
    grip.start();
    draw(player, creature, anchor, feet, dest, total, burst.effects());
    return true;
  }

  private void draw(PlayerRef player, LivingRef creature, BlockRef anchor, Loc feet, Loc dest, int held,
                    List<EffectInstance> effects) {
    Config c = getConfig();
    Rgb color = BrewFx.color(effects);
    Loc base = feet.withY(anchor.y() + 1D);
    int ticks = held + c.releaseTicks;
    FxArgs args = FxArgs.builder().color("color", color).vector("top", feet.position()).vector("rest", dest.position())
        .number("height", creature.height()).integer("climb", c.climbTicks).integer("drag", c.dragTicks)
        .integer("ticks", ticks).build();
    cue(base, new FxCue(BrewingDeclarations.Cues.STRANGLING_IVY, args), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 6, 0.3D, 0.8D, 0.3D, 0D, 0D)
            .sound(Id.minecraft("block.vine.place"), 0.6F, 0.9F));
    rig(player, base, feet, dest, creature.height(), ticks);
  }

  private void rig(PlayerRef player, Loc base, Loc feet, Loc dest, double height, int ticks) {
    Config c = getConfig();
    DisplayRig rig = DisplayRig.open(this, base, RIG_REACH, ticks + 2, FxKind.FUNCTIONAL, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    double reach = Math.max(0.2D, feet.y() + height * 0.5D - base.y());
    double wrap = Math.max(0.2D, dest.y() + height * 0.5D - base.y());
    BlockDisplayRef column = rig.block(VINE, column(0.05D), null);
    rig.reveal();
    rig.later(1, () -> pose(rig, column, column(reach), c.climbTicks));
    rig.later(c.climbTicks + 1, () -> pose(rig, column, column(wrap), c.dragTicks));
    rig.later(Math.max(c.climbTicks + c.dragTicks + 2, ticks - c.releaseTicks), () -> pose(rig, column, column(0.02D), c.releaseTicks));
  }

  private static void pose(DisplayRig rig, @Nullable BlockDisplayRef part, Transform pose, int ticks) {
    if (part != null) {
      rig.pose(part, pose, ticks);
    }
  }

  private static Transform column(double tall) {
    return DisplayRig.pinned(new Vec3(-0.45D, 0D, -0.45D), Quat.IDENTITY, new Vec3(0.9D, tall, 0.9D), PIVOT);
  }

  /** The lasting effects the cloud carries, from its own list and its base potion. */
  private static List<EffectInstance> lasting(AreaEffectCloudApplyEvent e) {
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(e.basePotion())) {
        if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    return effects;
  }

  private boolean flier(LivingRef creature) {
    Config c = getConfig();
    for (String type : c.fliers) {
      Id id = Id.tryParse(type);
      if (id != null && id.equals(creature.type())) {
        return !BEE.equals(id) || creature.has(EntityTrait.ENEMY) || (creature instanceof MobRef mob && mob.target() != null);
      }
    }
    return (creature.has(EntityTrait.MONSTER) || creature.has(EntityTrait.ENEMY)) && (creature.isClimbing() || open(creature));
  }

  /** Whether nothing solid lies within the ground gap below the creature and it is neither standing nor swimming. */
  private boolean open(LivingRef creature) {
    if (creature.isOnGround() || creature.isInWater()) {
      return false;
    }
    Loc at = creature.location();
    for (int below = 1; below <= getConfig().groundGap; below++) {
      if (at.world().blockAt(at.blockX(), at.blockY() - below, at.blockZ()).isSolid()) {
        return false;
      }
    }
    return true;
  }

  /** The first solid block below {@code creature} within {@code reach} when it is natural, else null; liquid ends the search. */
  private @Nullable BlockRef anchor(LivingRef creature, double reach) {
    Loc at = creature.location();
    for (int below = 1; below <= (int) reach; below++) {
      BlockRef block = at.world().blockAt(at.blockX(), at.blockY() - below, at.blockZ());
      if (block.isLiquid()) {
        return null;
      }
      if (block.isSolid()) {
        return XpProvenance.isPlayerPlaced(block) ? null : block;
      }
    }
    return null;
  }

  private record Burst(List<LivingRef> hits, List<EffectInstance> effects, Loc at, @Nullable UUID cloud) {
  }

  private static final class Tally {
    private final long at;
    private final Set<UUID> taken = new HashSet<>();

    private Tally(long at) {
      this.at = at;
    }
  }

  /** One held creature: waits out the climb, is drawn down, then held in place until the hold ends or it leaves. */
  private final class Grip {
    private final PlayerRef player;
    private final LivingRef creature;
    private final Loc from;
    private final Loc rest;
    private final int holdTicks;
    private final boolean hadGravity;
    private volatile @Nullable TaskHandle task;
    private int age;

    private Grip(PlayerRef player, LivingRef creature, Loc from, Loc rest, int holdTicks) {
      this.player = player;
      this.creature = creature;
      this.from = from;
      this.rest = rest;
      this.holdTicks = holdTicks;
      this.hadGravity = creature.hasGravity();
    }

    private void start() {
      creature.setGravity(true);
      task = AdaptApi.scheduler().repeatEntity(creature, this::tick, 1L, 1L, this::end);
    }

    private void tick() {
      Config c = getConfig();
      age++;
      if (!creature.isValid() || creature.isDead() || !Roots.rooted(creature)) {
        end();
        return;
      }
      if (!creature.hasGravity()) {
        creature.setGravity(true);
      }
      int dragged = age - c.climbTicks;
      if (dragged > 0 && dragged <= c.dragTicks) {
        if (dragged % c.dragStepTicks == 0 || dragged == c.dragTicks) {
          double share = (double) dragged / c.dragTicks;
          Loc step = from.withY(from.y() + (rest.y() - from.y()) * share);
          // A low roof can refuse a step on the way down, so only the last one ends the grip.
          if (!SafeTeleport.moveEntity(StranglingIvy.this, player, creature, step) && dragged == c.dragTicks) {
            end();
          }
        }
        return;
      }
      if (dragged > c.dragTicks) {
        Loc now = creature.location();
        double dx = now.x() - rest.x();
        double dz = now.z() - rest.z();
        if (dx * dx + dz * dz > c.leash * c.leash || dragged > c.dragTicks + holdTicks) {
          end();
        }
      }
    }

    private void end() {
      if (!grips.remove(creature.uuid(), this)) {
        return;
      }
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
      if (creature.isValid()) {
        Roots.release(creature);
        creature.setGravity(hadGravity);
      }
    }
  }

  @ConfigDescription("A harmful splash or cloud you brewed that catches a flying creature grows ivy that drags it down and holds it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far below a flying creature the ivy searches for ground at levels 1, 2 and 3, in blocks.", impact = "Higher values catch fliers from higher up.")
    double[] reachByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "How long a dragged creature is held at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold fliers longer.")
    long[] holdMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Most creatures one throw grounds at levels 1, 2 and 3.", impact = "Higher values ground bigger flocks.")
    int[] maxPerThrowByLevel = {3, 4, 6};
    @ConfigDoc(value = "Creature types that always count as fliers.", impact = "Add a type to make it draggable from the ground too.")
    String[] fliers = {"minecraft:phantom", "minecraft:blaze", "minecraft:ghast", "minecraft:vex", "minecraft:breeze", "minecraft:bee"};
    @ConfigDoc(value = "How high above the ground block a ghast is left, in blocks.", impact = "Higher values leave ghasts higher up.")
    double ghastHover = 2D;
    @ConfigDoc(value = "Multiplier on the length of the brew's lasting effects on a held creature.", impact = "Higher values poison held creatures longer.")
    double lastingStretch = 1.5D;
    @ConfigDoc(value = "Ticks the ivy takes to climb to the creature before the pull starts.", impact = "Higher values give the creature longer to flee.")
    int climbTicks = 6;
    @ConfigDoc(value = "Ticks the pull down to the ground takes.", impact = "Higher values drag more slowly.")
    int dragTicks = 10;
    @ConfigDoc(value = "Ticks between moves while a creature is dragged.", impact = "Lower values move it more smoothly at more cost.")
    int dragStepTicks = 2;
    @ConfigDoc(value = "Ticks the ivy takes to wither when the hold ends.", impact = "Higher values leave the vine up longer.")
    int releaseTicks = 6;
    @ConfigDoc(value = "How far a held creature may be knocked from its spot before the hold ends, in blocks.", impact = "Higher values keep the hold through knockback.")
    double leash = 3D;
    @ConfigDoc(value = "Blocks below a creature that must be open for it to count as airborne.", impact = "Higher values make low hoppers count as airborne.")
    int groundGap = 2;
    @ConfigDoc(value = "Share of speed an airborne player keeps after the splash.", impact = "Lower values slow players harder.")
    double playerSpeedShare = 0.5D;
    @ConfigDoc(value = "Length of the Slowness I an airborne player gets, in ticks.", impact = "Higher values slow players longer.")
    int playerSlownessTicks = 40;
  }
}
