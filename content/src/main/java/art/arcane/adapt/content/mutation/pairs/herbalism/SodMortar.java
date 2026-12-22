package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHeave;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Excavation, second ability: a Clod Hurler throw at a hostile spends Earthen Gut's loam and flies
 * as a sod bomb instead. It bursts where it strikes: area damage, mobs thrown back and slowed, players only lightly
 * slowed, and short grass and ferns sprouting in the burst. Natural hostiles it kills give loam back.
 */
public final class SodMortar extends PairAbility<SodMortar.Config> implements ExcavationClodHurler.ThrowHook {
  static final String CUE = "sod_mortar";
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SHORT_GRASS = Id.minecraft("short_grass");
  private static final Id FERN = Id.minecraft("fern");
  private Subscription throwing = Subscription.NONE;

  public SodMortar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
    requires(ExcavationClodHurler.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().loamByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    throwing = ExcavationClodHurler.onThrow(this);
  }

  @Override
  public void unregister() {
    throwing.cancel();
    throwing = Subscription.NONE;
    super.unregister();
  }

  /** Takes the dig over when the throw has a hostile to aim at and the bank can pay; Clod Hurler then throws nothing. */
  @Override
  public boolean claim(PlayerRef owner, BlockRef dug, @Nullable LivingRef target) {
    int level = getActiveLevel(owner);
    EarthenGut gut = EarthenGut.of(this);
    if (target == null || level <= 0 || gut == null || gut.loam(owner) < byLevel(getConfig().loamByLevel, level)) {
      return false;
    }
    return fire(owner, target, dug.center(), false, new Throw(dug, target));
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw shot = context(Throw.class);
    PlayerRef player = use.player();
    ExcavationClodHurler hurler = owned(ExcavationClodHurler.ID, ExcavationClodHurler.class);
    EarthenGut gut = EarthenGut.of(this);
    int level = use.level();
    int cost = byLevel(getConfig().loamByLevel, level);
    if (shot == null || hurler == null || gut == null || gut.loam(player) < cost) {
      return Outcome.MISSED;
    }
    Loc from = shot.dug().center().add(0D, getConfig().launchLift, 0D);
    double damage = byLevel(getConfig().damageByLevel, level);
    boolean flung = hurler.fling(player, from, shot.target(), damage,
        (LivingRef struck) -> burst(player, struck, level));
    if (!flung || !gut.spend(player, cost)) {
      return Outcome.MISSED;
    }
    addStat(player, "herbalism.sod-mortar.thrown", 1);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    HerbalismFidelity.cue(this, from, CUE, FxArgs.builder().integer("phase", 0)
            .vector("target", shot.target().location().position()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.EXCAVATION_SOIL, 0.8F), 4, 0D, 0D, 0D, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_GRASS_BREAK, 0.7F, 0.8F));
    return Outcome.QUIET;
  }

  /** The sod bomb bursts on {@code struck}, which Clod Hurler already dealt the damage to. */
  void burst(PlayerRef player, LivingRef struck, int level) {
    if (!player.isOnline()) {
      return;
    }
    Loc at = struck.location();
    double radius = byLevel(getConfig().radiusByLevel, level);
    double damage = byLevel(getConfig().damageByLevel, level);
    int returned = 0;
    int hit = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(player.uuid())) {
        continue;
      }
      boolean primary = target.uuid().equals(struck.uuid());
      if (primary && target.isDead()) {
        returned += natural(player, target) ? getConfig().loamPerKill : 0;
        continue;
      }
      if (target.isDead() || target.location().position().distance(at.position()) > radius
          || !TargetRules.harmable(this, player, target) || isProtectedFriendly(player, target)) {
        continue;
      }
      if (target instanceof PlayerRef other) {
        if (ExcavationHeave.heave(player, other, damage, other.velocity(), SLOWNESS, getConfig().playerSlowTicks,
            getConfig().playerSlowAmplifier)) {
          hit++;
        }
        continue;
      }
      Vec3 push = push(at.position(), target.location().position());
      if (primary) {
        if (TargetRules.movable(player, target)) {
          target.setVelocity(push);
        }
        target.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
        hit++;
      } else if (ExcavationHeave.heave(player, target, damage,
          TargetRules.movable(player, target) ? push : target.velocity(), SLOWNESS, getConfig().slowTicks,
          getConfig().slowAmplifier)) {
        hit++;
      }
      if (target.isDead() && natural(player, target)) {
        returned += getConfig().loamPerKill;
      }
    }
    EarthenGut gut = EarthenGut.of(this);
    if (returned > 0 && gut != null) {
      gut.bank(player, returned);
    }
    if (hit > 0) {
      addStat(player, "herbalism.sod-mortar.hits", hit);
    }
    int grown = sprout(player, at);
    HerbalismFidelity.cue(this, at, CUE, FxArgs.builder().integer("phase", 1).number("radius", radius)
            .integer("grown", grown).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.ring(Particles.dust(SkillMaterial.EXCAVATION_SOIL, 1F), radius, 16, 0.1D)
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 6, 0D, 0.3D, 0D, radius * 0.5D, 0.02D)
            .chord(Sounds.BLOCK_GRASS_BREAK, 1F, 0.8F, Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.7F));
  }

  private boolean natural(PlayerRef player, LivingRef killed) {
    return killed.has(EntityTrait.ENEMY) && MobOrigin.paysKillReward(getSkill(), player, killed);
  }

  private Vec3 push(Vec3 center, Vec3 at) {
    Vec3 away = at.subtract(center).withY(0D);
    Vec3 flat = away.lengthSquared() <= 1.0E-4D ? Vec3.ZERO : away.normalize().multiply(getConfig().knockSpeed);
    return new Vec3(flat.x(), getConfig().liftSpeed, flat.z());
  }

  /** Short grass and ferns into open air above grass, dirt or moss in the burst's 3 by 3; the count grown. */
  int sprout(PlayerRef player, Loc at) {
    WorldRef world = at.world();
    int baseY = at.blockY();
    int grown = 0;
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        if (grown >= getConfig().maxSprouts) {
          return grown;
        }
        BlockRef spot = open(world, at.blockX() + dx, baseY, at.blockZ() + dz);
        if (spot == null || !canBlockPlace(player, spot.location())) {
          continue;
        }
        spot.setType(random.nextDouble() < getConfig().fernChance ? FERN : SHORT_GRASS, false);
        XpProvenance.recordBonemeal(spot);
        grown++;
      }
    }
    return grown;
  }

  /** The air block on grass, dirt or moss nearest the burst's height in this column, or null. */
  private @Nullable BlockRef open(WorldRef world, int x, int y, int z) {
    for (int dy : new int[]{0, 1, -1}) {
      BlockRef spot = world.blockAt(x, y + dy, z);
      BlockRef ground = world.blockAt(x, y + dy - 1, z);
      if (spot.isAir() && ground.type().isMinecraft() && getConfig().sproutGround.contains(ground.type().path())) {
        return spot;
      }
    }
    return null;
  }

  private record Throw(BlockRef dug, LivingRef target) {
  }

  @ConfigDescription("Clod Hurler spends banked loam to throw a sod bomb that bursts, throws mobs back and tangles them in grass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Loam one throw spends at levels 1, 2 and 3.", impact = "Higher values drain the bank faster.")
    int[] loamByLevel = {4, 6, 8};
    @ConfigDoc(value = "Burst radius at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a pack.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Damage the burst deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Sideways speed mobs are thrown back with, about 2 blocks.", impact = "Higher values throw mobs further.")
    double knockSpeed = 0.6D;
    @ConfigDoc(value = "Upward speed mobs are thrown with, about 1 block.", impact = "Higher values throw mobs higher.")
    double liftSpeed = 0.42D;
    @ConfigDoc(value = "Ticks of Slowness mobs in the burst get.", impact = "Higher values hold them longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier for mobs; 1 is Slowness II.", impact = "Higher values slow them more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks of Slowness players in the burst get.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier for players; 0 is Slowness I.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Loam each natural hostile the burst kills gives back.", impact = "Higher values refill the bank in fights.")
    int loamPerKill = 2;
    @ConfigDoc(value = "Most grass and ferns one burst grows.", impact = "Higher values grow more turf.")
    int maxSprouts = 9;
    @ConfigDoc(value = "Chance each sprout is a fern instead of short grass, from 0 to 1.", impact = "Higher values grow more ferns.")
    double fernChance = 0.3D;
    @ConfigDoc(value = "Ground the burst grows grass on.", impact = "Adding blocks lets turf grow on more ground.")
    List<String> sproutGround = new ArrayList<>(List.of("grass_block", "dirt", "coarse_dirt", "podzol", "rooted_dirt",
        "moss_block"));
    @ConfigDoc(value = "Height above the dug block's centre the sod leaves from, in blocks.", impact = "Higher values launch it higher.")
    double launchLift = 0.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_500L, 3_000L};
    }
  }
}
