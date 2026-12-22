package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Discovery, second ability: every second, each creature moving through or standing in plants near
 * you is outlined for you alone. Sneaking players are seen from half the range, and invisible players only while they
 * move through plants. Outlines are private glow and never change the world.
 */
public final class WhisperingGrass extends PairAbility<WhisperingGrass.Config> {
  static final String CUE = "whispering_grass";
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/herbalism_whispering_grass"), 380);
  private static final Rgb HOSTILE = SkillMaterial.HUNTER_BLOOD;
  private static final Rgb PASSIVE = SkillMaterial.HERBALISM_LEAF;
  private static final Rgb PLAYER = SkillMaterial.DISCOVERY_BRASS;
  private static final Id RUSTLE = Id.minecraft("block.grass.step");
  private static final Id LUSH_CAVES = Id.minecraft("lush_caves");
  private static final double MOVED = 0.0025D;
  private static final int MOST_RIPPLES = 6;
  private static final double BODY_HEIGHT = 1D;

  private final Map<UUID, Set<UUID>> outlined = playerState();
  private final Map<UUID, double[]> seen = new ConcurrentHashMap<>();

  public WhisperingGrass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("short_grass"));
    requires(Omniscience.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().sneakRadiusByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> {
          if (player.isOnline() && getActiveLevel(player) > 0 && outside(player)) {
            fire(player, null, player.location(), false);
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    outlined.remove(e.player().uuid());
  }

  private boolean outside(PlayerRef player) {
    BlockRef at = player.world().blockAt(player.location());
    return LUSH_CAVES.equals(at.biome()) || at.skyLight() >= getConfig().minSkyLight;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef viewer = use.player();
    double reach = byLevel(getConfig().radiusByLevel, use.level());
    double sneakReach = byLevel(getConfig().sneakRadiusByLevel, use.level());
    Loc here = viewer.location();
    long tick = AdaptApi.clock().tick();
    List<Spotted> spotted = new ArrayList<>();
    for (EntityRef near : viewer.nearbyEntities(reach, reach, reach)) {
      if (!(near instanceof LivingRef living) || near.uuid().equals(viewer.uuid()) || near.has(EntityTrait.ARMOR_STAND)
          || living.isDead() || !living.isValid()) {
        continue;
      }
      double distance = living.location().position().distance(here.position());
      boolean player = living instanceof PlayerRef;
      boolean moving = moved(living, tick);
      if (distance > reach || (player && ((PlayerRef) living).isSneaking() && distance > sneakReach)
          || (living.isInvisible() && !moving) || !inPlants(living)) {
        continue;
      }
      spotted.add(new Spotted(living, distance, player ? PLAYER : hostile(living) ? HOSTILE : PASSIVE,
          !player && hostile(living)));
    }
    spotted.sort(Comparator.comparingDouble(Spotted::distance));
    if (spotted.size() > getConfig().maxOutlines) {
      spotted = new ArrayList<>(spotted.subList(0, getConfig().maxOutlines));
    }
    Set<UUID> before = outlined.getOrDefault(viewer.uuid(), Set.of());
    Set<UUID> now = new HashSet<>();
    List<Spotted> fresh = new ArrayList<>();
    boolean freshHostile = false;
    for (Spotted target : spotted) {
      now.add(target.mob().uuid());
      ViewerGlowPort.current().setFor(LAYER, target.mob(), viewer, target.color(), getConfig().glowTicks);
      if (!before.contains(target.mob().uuid())) {
        fresh.add(target);
        freshHostile |= target.hostile();
      }
    }
    outlined.put(viewer.uuid(), now);
    if (fresh.isEmpty()) {
      return spotted.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
    }
    ripple(viewer, fresh);
    if (freshHostile) {
      Fx.sound(this, viewer, here, RUSTLE, getConfig().rustleVolume, 1F, FxKind.AESTHETIC);
    }
    return Outcome.QUIET;
  }

  private void ripple(PlayerRef viewer, List<Spotted> fresh) {
    FxArgs.Builder args = FxArgs.builder().entity("viewer", viewer.uuid());
    int count = Math.min(MOST_RIPPLES, fresh.size());
    args.integer("count", count);
    for (int i = 0; i < count; i++) {
      Vec3 at = fresh.get(i).mob().location().position();
      args.vector("t" + i, at).color("c" + i, fresh.get(i).color());
    }
    HerbalismFidelity.cue(this, viewer.location().add(0D, BODY_HEIGHT, 0D), CUE, args.build(), FxPriority.AMBIENT,
        FxKind.FUNCTIONAL, viewer, (FxEmitter fx) -> {
        });
  }

  /** Moved since the last second, counted once per tick however many viewers ask. */
  private boolean moved(LivingRef creature, long tick) {
    Vec3 p = creature.location().position();
    double[] last = seen.get(creature.uuid());
    if (last != null && last[3] == tick) {
      return last[4] > 0D;
    }
    boolean moving = last != null && p.distanceSquared(new Vec3(last[0], last[1], last[2])) > MOVED;
    seen.put(creature.uuid(), new double[] {p.x(), p.y(), p.z(), tick, moving ? 1D : 0D});
    if (seen.size() > getConfig().maxRemembered) {
      seen.keySet().removeIf((UUID id) -> seen.get(id) != null && seen.get(id)[3] < tick - getConfig().forgetTicks);
    }
    return moving;
  }

  private boolean inPlants(LivingRef creature) {
    Loc feet = creature.location();
    BlockRef foot = feet.world().blockAt(feet);
    return HerbalismParts.isPlant(foot.type()) || HerbalismParts.isPlant(foot.relative(0, 1, 0).type());
  }

  private static boolean hostile(LivingRef living) {
    return living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY);
  }

  private record Spotted(LivingRef mob, double distance, Rgb color, boolean hostile) {
  }

  @ConfigDescription("Creatures moving through or standing in plants near you are outlined for you alone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far plants tell you of creatures at levels 1, 2 and 3, in blocks.", impact = "Higher values outline creatures further away.")
    double[] radiusByLevel = {24D, 32D, 48D};
    @ConfigDoc(value = "How far sneaking players are outlined at levels 1, 2 and 3, in blocks.", impact = "Higher values make sneaking safer to spot.")
    double[] sneakRadiusByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "Most creatures outlined at once.", impact = "Lower values keep the view clear and cheaper.")
    int maxOutlines = 24;
    @ConfigDoc(value = "How long each outline lasts, in ticks.", impact = "Values below 20 make outlines flicker between checks.")
    int glowTicks = 40;
    @ConfigDoc(value = "Least sky light at your feet to count as outdoors; lush caves always count.", impact = "Raise it to switch the ability off under cover.")
    int minSkyLight = 1;
    @ConfigDoc(value = "Volume of the rustle when a hostile creature is first outlined.", impact = "Set 0 for silence.")
    float rustleVolume = 0.3F;
    @ConfigDoc(value = "Creatures whose last position is kept to tell who is moving.", impact = "Higher values keep more positions in memory.")
    int maxRemembered = 512;
    @ConfigDoc(value = "Ticks after which a creature's remembered position is dropped.", impact = "Higher values keep positions longer.")
    long forgetTicks = 200L;
  }
}
