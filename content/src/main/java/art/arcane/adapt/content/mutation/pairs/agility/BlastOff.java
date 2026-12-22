package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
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
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Agility leading Nether, third ability: a Skyrunner high jump from the ground goes off like a ghast blast. You rise
 * higher, and every creature around the take-off is hurt, thrown away and set burning for Brimstone's time. No blocks
 * break and you take nothing from your own blast.
 */
public final class BlastOff extends PairAbility<BlastOff.Config> {
  private static final Id CUE = Id.adapt("agility/blast_off");
  private final List<Subscription> hooks = new ArrayList<>();
  private final AgilityMoves.HighJumpSpotter jumps = new AgilityMoves.HighJumpSpotter(this, true, this::watching, this::launched);

  public BlastOff(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gunpowder"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0) + " blocks", 2);
    statLore(v, Format.f(getConfig().heightScale, 1) + "x", 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(AgilitySuperJump.heightScale((PlayerRef player) -> armed(player) ? getConfig().heightScale : 1D));
  }

  @Override
  public void unregister() {
    for (Subscription hook : hooks) {
      hook.cancel();
    }
    hooks.clear();
    super.unregister();
  }

  /** The next high jump will blast: the jump height is raised only while it is. */
  private boolean armed(PlayerRef player) {
    return isRuntimeRegistered() && player.isOnGround() && getActiveLevel(player) > 0 && readyToFire(player);
  }

  private boolean watching(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void launched(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Loc at = player.location();
    double radius = byLevel(getConfig().radiusByLevel, level);
    double damage = byLevel(getConfig().damageByLevel, level);
    int hits = 0;
    for (EntityRef entity : player.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(player.uuid()) || target.isDead()
          || target.location().distance(at) > radius || !TargetRules.harmable(this, player, target)
          || getActiveDamageLevel(player, target) <= 0) {
        continue;
      }
      AbilityDamage.deal(target, damage, player);
      throwOff(target, at);
      AgilityNetherFire.ignite(player, target);
      hits++;
    }
    addStat(player, "agility.blast-off.blasts", 1);
    if (hits > 0) {
      addStat(player, "agility.blast-off.hits", hits);
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(at, new FxCue(CUE, AgilityMoves.args(this).number("radius", radius)
        .color("ember", SkillMaterial.NETHER_EMBER).color("air", SkillMaterial.AGILITY_AIR).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.FLASH, 1, 0D, 0.1D, 0D, 0D, 0D)
            .ring(Particles.FLAME, radius * 0.5D, getConfig().plainRingFlames, 0.1D)
            .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.9F, 1.1F));
    return Outcome.QUIET;
  }

  private void throwOff(LivingRef target, Loc from) {
    Vec3 away = target.location().position().subtract(from.position()).withY(0D);
    Vec3 flat = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(getConfig().knockback);
    Vec3 push = target.velocity().add(flat.x(), getConfig().knockbackLift, flat.z());
    if (target instanceof PlayerRef struck) {
      MotionPush.velocity(struck, push);
    } else {
      target.setVelocity(push);
    }
  }

  @ConfigDescription("A high jump from the ground blasts creatures around you away and sets them burning as you rise.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the take-off the blast reaches at levels 1, 2 and 3.", impact = "Higher values clear a wider swarm.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Damage each creature in the blast takes at levels 1, 2 and 3.", impact = "Higher values hurt the swarm more.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How much higher the blasting jump goes, as a multiple of the high jump.", impact = "Higher values rocket you further up.")
    double heightScale = 1.5D;
    @ConfigDoc(value = "Sideways throw given to each creature, in blocks per tick.", impact = "Higher values scatter the swarm further.")
    double knockback = 1.1D;
    @ConfigDoc(value = "Upward throw given to each creature, in blocks per tick.", impact = "Higher values lift them off their feet.")
    double knockbackLift = 0.45D;
    @ConfigDoc(value = "Flames in the take-off ring on plain clients.", impact = "Higher values draw a denser ring.")
    int plainRingFlames = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
