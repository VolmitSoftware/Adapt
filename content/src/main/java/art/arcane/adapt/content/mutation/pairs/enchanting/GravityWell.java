package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.kinetics.KineticsKit;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Kinetics, second ability: a mace smash with Density drags every mob around it into the crater and
 * holds it there; Breach keeps its armor cut on the held mobs and the top level adds a share of the Density bonus.
 */
public final class GravityWell extends PairAbility<GravityWell.Config> {
  private static final String BREACH_SLOT = "breach";
  private static final int TICK_MILLIS = 50;
  private static final Id SOUND_PULL = Id.minecraft("entity.warden.sonic_charge");
  private static final Id SOUND_HOLD = Id.minecraft("block.heavy_core.place");

  private final Map<UUID, Long> pulledAt = new ConcurrentHashMap<>();
  private final Map<UUID, Double> falls = new ConcurrentHashMap<>();
  private final Map<UUID, TaskHandle> pulls = new ConcurrentHashMap<>();

  public GravityWell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    KineticsKit.onSmash(getId(), this::smashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().holdMillisByLevel, level) / 1000D, 1), 1);
    statLore(v, Format.pc(level >= getConfig().shareAtLevel ? getConfig().densityShareAtTopLevel : 0D, 0), 2);
  }

  /** The fall behind a mace hit, since Paper clears it before the smash attempt posts. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && player.fallDistance() >= MaceSmash.SMASH_FALL) {
      if (falls.size() > getConfig().maxTracked) {
        falls.clear();
      }
      falls.put(player.uuid(), (double) player.fallDistance());
    }
  }

  private void smashed(PlayerRef player, Loc impact) {
    Double fall = falls.remove(player.uuid());
    ItemRef mace = player.inventory().mainHand();
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0 || !ItemKinds.isMace(mace)
        || mace.enchantmentLevel(EnchantBoost.DENSITY) <= 0) {
      return;
    }
    fire(player, null, impact, false, new Smash(impact, fall == null ? MaceSmash.SMASH_FALL : fall, mace.copy()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    PlayerRef player = use.player();
    if (smash == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int density = smash.mace().enchantmentLevel(EnchantBoost.DENSITY);
    double radius = getConfig().radiusPerDensity * density;
    int holdTicks = (int) Math.max(1L, byLevel(getConfig().holdMillisByLevel, level) / TICK_MILLIS);
    double breach = EnchantBoost.breachShare(smash.mace().enchantmentLevel(EnchantBoost.BREACH));
    double share = level >= getConfig().shareAtLevel
        ? getConfig().densityShareAtTopLevel * EnchantBoost.densityBonus(density, smash.fall()) : 0D;
    List<MobRef> caught = new ArrayList<>();
    for (EntityRef near : player.world().nearbyEntities(smash.impact().position(), radius, radius, radius)) {
      if (near instanceof MobRef mob && candidate(player, mob, smash.impact(), radius)) {
        caught.add(mob);
      }
    }
    if (caught.isEmpty()) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    for (MobRef mob : caught) {
      pulledAt.put(mob.uuid(), now);
      pull(player, mob, smash.impact(), holdTicks, breach, share);
    }
    if (pulledAt.size() > getConfig().maxTracked) {
      pulledAt.values().removeIf((Long at) -> now - at > gapTicks());
    }
    effects(player, smash.impact(), radius, holdTicks);
    return Outcome.QUIET;
  }

  private long gapTicks() {
    return getConfig().perMobGapMillis / TICK_MILLIS;
  }

  private boolean candidate(PlayerRef player, MobRef mob, Loc impact, double radius) {
    Long last = pulledAt.get(mob.uuid());
    if (last != null && AdaptApi.clock().tick() - last < gapTicks()) {
      return false;
    }
    Loc at = mob.location();
    return mob.isValid() && !mob.isDead() && at.sameWorld(impact) && at.distance(impact) <= radius
        && !TargetRules.isBoss(mob) && TargetRules.movable(player, mob) && TargetRules.harmable(this, player, mob)
        && open(impact, mob);
  }

  /** No block stands between the crater and the mob's body. */
  private static boolean open(Loc impact, MobRef mob) {
    Vec3 from = impact.position().add(0D, 0.5D, 0D);
    Vec3 to = mob.location().position().add(0D, mob.boundingBox().height() * 0.5D, 0D);
    Vec3 line = to.subtract(from);
    double length = line.length();
    return length < 1.0E-3D || mob.world().rayTraceBlock(from, line.normalize(), length, false) == null;
  }

  private void pull(PlayerRef player, MobRef mob, Loc impact, int holdTicks, double breach, double share) {
    int pullTicks = getConfig().pullTicks;
    int[] step = {0};
    TaskHandle[] self = new TaskHandle[1];
    Runnable tick = () -> {
      step[0]++;
      Vec3 gap = impact.position().subtract(mob.location().position());
      Vec3 toward = gap.multiply(1D / Math.max(1, pullTicks - step[0] + 1));
      mob.setVelocity(new Vec3(toward.x(), Math.min(getConfig().maxLift, Math.max(-0.2D, toward.y())), toward.z()));
      if (step[0] >= pullTicks) {
        self[0].cancel();
        pulls.remove(mob.uuid());
        hold(player, mob, holdTicks, breach, share);
      }
    };
    self[0] = AdaptApi.scheduler().repeatEntity(mob, tick, 1L, 1L, () -> pulls.remove(mob.uuid()));
    TaskHandle previous = pulls.put(mob.uuid(), self[0]);
    if (previous != null) {
      previous.cancel();
    }
  }

  private void hold(PlayerRef player, MobRef mob, int holdTicks, double breach, double share) {
    if (!Roots.apply(this, mob, holdTicks, player, 0D)) {
      return;
    }
    Roots.daze(this, mob, holdTicks, player);
    if (breach > 0D) {
      AdaptAttributeService.get().applyTimed(mob, getId().toString(), BREACH_SLOT, Attributes.ARMOR, -breach,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, holdTicks);
    }
    if (share > 0D && !Mutations.farmed(player, mob)) {
      AbilityDamage.deal(mob, share, player);
    }
  }

  private void effects(PlayerRef player, Loc impact, double radius, int holdTicks) {
    EnchantingCues.play(this, impact, EnchantingDeclarations.CUE_GRAVITY_WELL,
        FxArgs.builder().number("radius", radius).integer("hold", holdTicks).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx
            .ring(Particles.dust(SkillMaterial.ENCHANTING_INK, 1F), Math.min(radius, getConfig().fallbackRingMax), 16, 0.1D)
            .particle(Particles.ENCHANT, 12, 0D, 0.4D, 0D, radius * 0.3D, 0.2D)
            .sound(SOUND_PULL, 0.6F, 0.6F)
            .sound(SOUND_HOLD, 0.5F, 0.8F));
    EnchantingPairKit.packMark(this, impact, player, PackLook.RUNE_RING_WIDE, SkillMaterial.ENCHANTING_INK,
        new Vec3(radius * 2D, radius * 2D, radius * 2D), Quat.IDENTITY, Math.min(holdTicks, getConfig().pullTicks * 4));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    falls.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (TaskHandle pull : pulls.values()) {
      pull.cancel();
    }
    pulls.clear();
    pulledAt.clear();
    falls.clear();
    super.unregister();
  }

  private record Smash(Loc impact, double fall, ItemRef mace) {
  }

  @ConfigDescription("A mace smash with Density pulls nearby mobs into the crater and holds them there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of pull radius for each Density level on the mace.", impact = "Higher values pull from farther away.")
    double radiusPerDensity = 2D;
    @ConfigDoc(value = "Milliseconds a pulled mob is held at levels 1, 2 and 3.", impact = "Higher values hold packs longer.")
    long[] holdMillisByLevel = {1000L, 1500L, 2000L};
    @ConfigDoc(value = "Milliseconds before the same mob can be pulled again.", impact = "Lower values let a pack be pulled on every smash.")
    long perMobGapMillis = 4000L;
    @ConfigDoc(value = "Lowest level at which held mobs also take a share of the smash's Density bonus.", impact = "Lower values bring the damage earlier.")
    int shareAtLevel = 3;
    @ConfigDoc(value = "Share of the smash's Density bonus each held mob takes at that level.", impact = "Higher values hurt held mobs more.")
    double densityShareAtTopLevel = 0.2D;
    @ConfigDoc(value = "Ticks the pull drags a mob to the crater before the hold begins.", impact = "Higher values make the pull slower.")
    int pullTicks = 4;
    @ConfigDoc(value = "Most upward speed the pull gives a mob, in blocks per tick.", impact = "Higher values lift mobs more.")
    double maxLift = 0.4D;
    @ConfigDoc(value = "Largest ring radius the plain particle fallback draws.", impact = "Higher values draw wider rings for players without cues.")
    double fallbackRingMax = 8D;
    @ConfigDoc(value = "Most mobs and players tracked before the oldest records are dropped.", impact = "Higher values remember more pulls.")
    int maxTracked = 1024;
  }
}
