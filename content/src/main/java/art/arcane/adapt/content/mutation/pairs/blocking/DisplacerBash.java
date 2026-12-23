package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Rift, second ability: a landed shield bash knocks a hostile mob through a rift, out along the bash
 * to the farthest spot it may land, where it stands confused. Players, bosses and every claimed creature are only
 * knocked back as the bash already does.
 */
public final class DisplacerBash extends ShieldAbility<DisplacerBash.Config> {
  private static final int CARD_TICKS = 10;

  private final Map<UUID, Long> dazed = new ConcurrentHashMap<>();

  public DisplacerBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"), Hook.BASH);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().confusedTicks * 50L, 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (displaceable(target)) {
      fire(striker, target, target.location(), false);
    }
  }

  /** A hostile, unclaimed, unowned, unleashed mob that is no boss, villager or golem. */
  static boolean displaceable(LivingRef target) {
    return !(target instanceof PlayerRef) && target.isValid() && !target.isDead()
        && (target.has(EntityTrait.ENEMY) || target.has(EntityTrait.MONSTER))
        && target.tameOwner() == null && target.vehicle() == null && target.passengers().isEmpty()
        && !target.has(EntityTrait.VILLAGER) && !target.has(EntityTrait.GOLEM)
        && !TargetRules.isBoss(target) && !TargetRules.claimed(target)
        && !AdaptApi.platform().host().animals().isLeashed(target);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !displaceable(target)) {
      return Outcome.MISSED;
    }
    Loc from = target.location();
    Vec3 along = from.position().subtract(p.location().position()).withY(0D);
    if (along.lengthSquared() < 1.0E-6D) {
      along = GuardFx.level(p);
    }
    Loc to = landing(p, target, along.normalize(), byLevel(getConfig().distanceByLevel, use.level()));
    if (to == null || !SafeTeleport.moveEntity(this, p, target, to)) {
      return Outcome.MISSED;
    }
    if (target instanceof MobRef mob) {
      LoseTarget.drop(mob);
    }
    dazed.put(target.uuid(), AdaptApi.clock().tick() + getConfig().confusedTicks);
    effects(p, target, from, to);
    return Outcome.QUIET;
  }

  /** The farthest spot along {@code along}, at most {@code reach} blocks out, in sight and admitted for the mob. */
  private @Nullable Loc landing(PlayerRef p, LivingRef target, Vec3 along, double reach) {
    Loc from = target.location();
    Vec3 middle = new Vec3(0D, target.height() * 0.5D, 0D);
    for (double out = Math.floor(reach); out >= getConfig().minimumBlocks; out -= 1D) {
      Loc spot = from.add(along.multiply(out)).withRotation(from.yaw(), from.pitch());
      if (RiftBlinkPath.hasClearSight(from.add(middle), spot.add(middle)) && SafeTeleport.admits(this, p, target, spot)) {
        return spot;
      }
    }
    return null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    Long until = dazed.get(e.entity().uuid());
    if (until == null) {
      return;
    }
    if (AdaptApi.clock().tick() >= until || !e.entity().isValid()) {
      dazed.remove(e.entity().uuid());
      return;
    }
    if (e.target() != null) {
      e.setCancelled(true);
    }
  }

  /** Whether {@code mob} still stands confused after a displacement. */
  boolean confused(LivingRef mob) {
    Long until = dazed.get(mob.uuid());
    return until != null && AdaptApi.clock().tick() < until;
  }

  private void effects(PlayerRef p, LivingRef mob, Loc from, Loc to) {
    double tall = mob.height();
    Vec3 middle = new Vec3(0D, tall * 0.5D, 0D);
    Vec3 shield = p.location().position().add(GuardFx.shieldOffset(p)).subtract(from.position());
    Vec3 back = to.position().subtract(from.position());
    FxArgs args = FxArgs.builder().vector("to", to.position()).vector("shield", shield.add(from.position()))
        .number("tall", tall).build();
    GuardFx.cue(this, from, BlockingDeclarations.CUE_DISPLACER_BASH, args, FxPriority.COMBAT, FxKind.FUNCTIONAL, p,
        (FxEmitter emitter) -> emitter
            .particle(Particles.PORTAL, 16, 0D, tall * 0.5D, 0D, 0.35D, 0.3D)
            .particle(Particles.REVERSE_PORTAL, 4, shield.x(), shield.y(), shield.z(), 0.15D, 0.02D)
            .particle(Particles.PORTAL, 16, back.x(), back.y() + tall * 0.5D, back.z(), 0.35D, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.1F));
    GuardFx.packCard(this, from.add(middle), p, PackLook.RIFT_TEAR, SkillMaterial.RIFT_VIOLET, Math.max(1D, tall * 0.8D),
        GuardFx.facing(GuardFx.level(p)), CARD_TICKS, (PlayerRef viewer) -> true);
    GuardFx.packCard(this, to.add(middle), p, PackLook.RIFT_TEAR, SkillMaterial.RIFT_VIOLET, Math.max(1D, tall * 0.8D),
        GuardFx.facing(GuardFx.level(p)), CARD_TICKS, (PlayerRef viewer) -> true);
  }

  @ConfigDescription("A landed shield bash knocks a hostile mob through a rift, several blocks away along the bash, and leaves it confused.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest blocks a bashed mob is knocked through the rift at levels 1, 2 and 3.", impact = "Higher values throw mobs farther out of the fight.")
    double[] distanceByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Nearest blocks a rift may land the mob; closer than this it is only knocked back.", impact = "Higher values skip short throws.")
    double minimumBlocks = 2D;
    @ConfigDoc(value = "Ticks a displaced mob cannot pick a target.", impact = "Higher values keep it out of the fight longer.")
    int confusedTicks = 60;
  }
}
