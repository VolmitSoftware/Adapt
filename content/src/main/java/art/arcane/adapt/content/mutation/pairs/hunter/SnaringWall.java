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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Blocking, third ability: a creature that reaches your planted Living Wall, at a face or an end, is
 * rooted there, put on your blood trail and given an extra Apex Predator stack on each of your hits while it holds.
 * Each creature snared once per wall shortens the wall's next cooldown.
 */
public final class SnaringWall extends PairAbility<SnaringWall.Config> {
  private final Map<UUID, Wall> walls = playerState();
  /** Creature to the owner whose snare holds it, read by the Apex step bonus. */
  private final Map<UUID, UUID> snared = new ConcurrentHashMap<>();
  private Subscription bonus = Subscription.NONE;

  public SnaringWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"));
    requires(LivingWall.ID, StalkersTrail.ID);
    setInterval(250);
  }

  /** One standing wall: where it is, and the creatures it has already snared. */
  private record Wall(Vec3 center, Vec3 facing, Set<UUID> caught) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.duration(getConfig().cooldownCutMillis, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    bonus.cancel();
    snared.clear();
    super.unregister();
  }

  private int extraStacks(PlayerRef player, EntityRef target) {
    UUID owner = snared.get(target.uuid());
    if (owner == null || !owner.equals(player.uuid())) {
      return 0;
    }
    if (!(target instanceof LivingRef living) || !Roots.rooted(living)) {
      snared.remove(target.uuid());
      return 0;
    }
    return getActiveLevel(player) > 0 ? getConfig().extraStacks : 0;
  }

  @Override
  public void onTick() {
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      if (getActiveLevel(player) > 0) {
        LivingWall.Span span = living().span(player.uuid());
        if (span == null || span.blocks().isEmpty()) {
          walls.remove(player.uuid());
        } else {
          AdaptApi.scheduler().runAt(span.center(), () -> scan(player, span));
        }
      }
    }
  }

  private LivingWall living() {
    return PairAbility.owned(LivingWall.ID, LivingWall.class);
  }

  private void scan(PlayerRef player, LivingWall.Span span) {
    Vec3 facing = span.facing().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 normal = facing.normalize();
    Vec3 center = span.center().position();
    Wall wall = walls.get(player.uuid());
    if (wall == null || !wall.center().equals(center) || !wall.facing().equals(normal)) {
      wall = new Wall(center, normal, new HashSet<>());
      walls.put(player.uuid(), wall);
      Vec3 along = new Vec3(-normal.z(), 0D, normal.x());
      cue(span.center(), new FxCue(HunterPairCues.SNARING_WALL, FxArgs.builder().vector("along", along)
              .vector("direction", normal).number("width", span.width()).flag("plant", true).build()),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          });
    }
    double band = getConfig().band;
    Vec3 along = new Vec3(-normal.z(), 0D, normal.x());
    double halfWidth = span.width() / 2D + band;
    double reach = Math.max(halfWidth, 0.5D + band) + 1D;
    int minY = Integer.MAX_VALUE;
    int maxY = Integer.MIN_VALUE;
    for (BlockRef block : span.blocks()) {
      minY = Math.min(minY, block.y());
      maxY = Math.max(maxY, block.y());
    }
    for (EntityRef entity : span.center().world().nearbyEntities(center, reach, (maxY - minY) / 2D + 3D, reach)) {
      if (!(entity instanceof LivingRef creature) || creature instanceof PlayerRef || creature.isDead()
          || wall.caught().contains(creature.uuid()) || !HunterSnares.rootable(creature)) {
        continue;
      }
      Vec3 offset = creature.location().position().subtract(center);
      double across = offset.dot(normal);
      double lateral = offset.dot(along);
      double y = creature.location().y();
      if (Math.abs(across) <= 0.5D + band && Math.abs(lateral) <= halfWidth && y >= minY - 1D && y <= maxY + 3D) {
        snare(player, wall, creature, center.add(normal.multiply(across)).add(along.multiply(Math.max(-halfWidth + band, Math.min(halfWidth - band, lateral)))));
      }
    }
  }

  private void snare(PlayerRef player, Wall wall, LivingRef creature, Vec3 anchor) {
    wall.caught().add(creature.uuid());
    fire(player, creature, creature.location(), false, anchor);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef creature = use.target();
    Vec3 anchor = context(Vec3.class);
    int level = use.level();
    if (creature == null || !Roots.apply(this, creature, byLevel(getConfig().rootTicksByLevel, level), player, 0D)) {
      return Outcome.MISSED;
    }
    snared.put(creature.uuid(), player.uuid());
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (stalkers != null) {
      stalkers.refresh(player, creature);
    }
    LivingWall wall = living();
    if (wall != null) {
      wall.reduceCooldown(player, getConfig().cooldownCutMillis, getConfig().maxCutShare);
    }
    Vec3 from = anchor == null ? player.location().position() : anchor;
    cue(creature.location(), new FxCue(HunterPairCues.SNARING_WALL, FxArgs.builder().vector("from", from)
            .flag("plant", false).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .burst(Particles.dust(SkillMaterial.HUNTER_BONE, 0.6F), 6, 0.3D)
            .sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.6F, 1.0F));
    addStat(player, "hunter.snaring-wall.snares", 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("Creatures that reach your planted Living Wall are rooted and put on your blood trail, and each one shortens the wall's next cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far past each face and end of the wall a creature is snared, in blocks.", impact = "Higher values snare creatures farther from the wall.")
    double band = 2D;
    @ConfigDoc(value = "How long a snared creature stays rooted at levels 1, 2 and 3, in ticks.", impact = "Higher values hold prey longer.")
    int[] rootTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Apex Predator stacks added to each of your hits on a rooted creature.", impact = "Higher values climb the ramp faster on held prey.")
    int extraStacks = 1;
    @ConfigDoc(value = "Time each snared creature takes off Living Wall's next cooldown, in milliseconds.", impact = "Higher values bring the next wall back sooner.")
    long cooldownCutMillis = 2_000L;
    @ConfigDoc(value = "Most of Living Wall's cooldown the snares of one wall can cut.", impact = "Higher values let a busy fight refresh the wall more.")
    double maxCutShare = 0.5D;
  }
}
