package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ranged leading Excavation, third ability: an arrow that hits a creature standing on soft ground, or strikes soft
 * ground within a few blocks of a hostile, tears up the earth and flings Clod Hurler clods at the other hostiles around
 * it. Each clod hits for a fixed damage and slows its target. Once per arrow.
 */
public final class ClodBurst extends PairAbility<ClodBurst.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final ProjectileMemo<Boolean> BURST = ProjectileMemo.create();

  public ClodBurst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().clodsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().slownessTicks * 50L, 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null || BURST.has(e.projectile()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (e.hitEntity() instanceof LivingRef struck && onSoft(struck)) {
      fire(player, struck, struck.location(), false, e);
    } else if (e.hitBlock() != null && ExcavationSoftFall.isSoftGround(e.hitBlock().type())
        && !hostilesAround(player, e.hitBlock().center(), getConfig().missRadius, null).isEmpty()) {
      fire(player, null, e.hitBlock().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    ExcavationClodHurler hurler = PairAbility.owned(ExcavationClodHurler.ID, ExcavationClodHurler.class);
    if (e == null || hurler == null || !hurler.isEnabled()) {
      return Outcome.MISSED;
    }
    LivingRef struck = e.hitEntity() instanceof LivingRef living ? living : null;
    Loc origin = struck == null ? e.hitBlock().center() : struck.location();
    Loc from = struck == null ? origin.add(0D, 0.8D, 0D) : origin.add(0D, struck.height() * 0.5D, 0D);
    BlockRef ground = struck == null ? e.hitBlock() : ground(struck);
    List<LivingRef> targets = hostilesAround(player, origin, getConfig().reach, struck);
    targets.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(origin)));
    double damage = byLevel(getConfig().damageByLevel, use.level());
    int clods = byLevel(getConfig().clodsByLevel, use.level());
    int flung = 0;
    for (LivingRef target : targets) {
      if (flung >= clods) {
        break;
      }
      if (hurler.fling(player, from, target, damage, (LivingRef hit) -> hit.addEffect(EffectInstance.of(SLOWNESS,
          getConfig().slownessTicks, getConfig().slownessAmplifier)))) {
        flung++;
      }
    }
    if (flung <= 0) {
      return Outcome.MISSED;
    }
    BURST.set(e.projectile(), true);
    Id soil = ground.type();
    cue(origin, new FxCue(RangedPairCues.CLOD_BURST, FxArgs.builder().id("block", soil).integer("clods", flung).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(ground.state()), 8, 0.4D, 0.1D, 0.4D, 0.15D, 0.1D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.7F, 0.9F));
    addStat(player, "ranged-excavation.clod-burst.clods", flung);
    return Outcome.INSTANT;
  }

  private static boolean onSoft(LivingRef creature) {
    return ExcavationSoftFall.isSoftGround(ground(creature).type());
  }

  /** The block the creature stands on: the one under its feet, or the one its feet are in when that is itself ground. */
  private static BlockRef ground(LivingRef creature) {
    BlockRef feet = creature.world().blockAt(creature.location());
    return ExcavationSoftFall.isSoftGround(feet.type()) ? feet : feet.relative(BlockFace.DOWN);
  }

  /** Hostile mobs the player may hurt within {@code radius} of {@code center}, never {@code except}. */
  private List<LivingRef> hostilesAround(PlayerRef player, Loc center, double radius, LivingRef except) {
    List<LivingRef> hostiles = new ArrayList<>();
    Vec3 at = center.position();
    for (EntityRef entity : center.world().nearbyEntities(at, radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.isDead() && living.isValid() && (except == null || !living.uuid().equals(except.uuid()))
          && living.location().distanceSquared(center) <= radius * radius && hostile(player, living)) {
        hostiles.add(living);
      }
    }
    return hostiles;
  }

  private boolean hostile(PlayerRef player, LivingRef living) {
    return !(living instanceof PlayerRef) && living.has(EntityTrait.ENEMY) && living.tameOwner() == null
        && !TargetRules.claimed(living) && TargetRules.harmable(this, player, living);
  }

  @ConfigDescription("An arrow hit on a creature standing on soft ground, or an arrow striking soft ground near a hostile, flings Clod Hurler clods at the other hostiles around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Clods one arrow flings, one per hostile, at levels 1, 2 and 3.", impact = "Higher values reach more of a crowd.")
    int[] clodsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage of each clod at levels 1, 2 and 3.", impact = "Higher values make clods hit harder.")
    double[] damageByLevel = {5D, 6D, 7D};
    @ConfigDoc(value = "Blocks around the impact searched for hostiles to fling clods at.", impact = "Higher values find targets farther away.")
    double reach = 8D;
    @ConfigDoc(value = "Blocks from a hostile an arrow striking soft ground still counts, with no creature hit.", impact = "Higher values let misses fire from farther.")
    double missRadius = 3D;
    @ConfigDoc(value = "Amplifier of the slowness a clod applies; 1 is Slowness II.", impact = "Higher values slow targets harder.")
    int slownessAmplifier = 1;
    @ConfigDoc(value = "Ticks of slowness a clod applies.", impact = "Higher values keep targets slowed longer.")
    int slownessTicks = 40;
  }
}
