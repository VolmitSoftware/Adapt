package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.tragoul.CorpseLanceBolts;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Agility, third ability: an arrow Untouchable sidesteps at a sprint comes back as a bone shard that
 * homes on its shooter and hits with Crimson Tide's thorns, draining the shooter into you.
 */
public final class BoneRebuke extends PairAbility<BoneRebuke.Config> {
  private final Map<UUID, Long> shotAt = playerState();
  private Subscription sidestepHook = Subscription.NONE;

  public BoneRebuke(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(Untouchable.ID, CrimsonTide.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    sidestepHook = Untouchable.onSidestep(this::sidestepped);
  }

  @Override
  public void unregister() {
    sidestepHook.cancel();
    super.unregister();
  }

  /** Untouchable sidestepped {@code projectile}: a sprinting player gets a shard for a living shooter in reach. */
  void sidestepped(PlayerRef player, ProjectileRef projectile) {
    EntityRef shooter = projectile.shooter();
    if (!player.isSprinting() || !(shooter instanceof LivingRef living) || living.uuid().equals(player.uuid())
        || getActiveLevel(player) <= 0 || !living.isValid() || living.isDead()
        || living.location().distance(player.location()) > getConfig().range) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = shotAt.get(living.uuid());
    if (last != null && now - last < getConfig().perShooterCooldownMillis) {
      return;
    }
    if (fire(player, living, projectile.location(), false)) {
      shotAt.put(living.uuid(), now);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc origin = use.at();
    if (!(use.target() instanceof LivingRef shooter) || origin == null || !canDamageTarget(player, shooter)) {
      return Outcome.MISSED;
    }
    double multiplier = shooter instanceof PlayerRef ? getConfig().playerMultiplier
        : byLevel(getConfig().multiplierByLevel, use.level());
    double damage = ThornsHits.thorns(player) * multiplier;
    if (damage <= 0D) {
      return Outcome.MISSED;
    }
    burst(player, origin, shooter);
    if (!CorpseLanceBolts.lance(this, LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE), player, origin, shooter,
        () -> strike(player, shooter, damage), () -> {
        }).isPresent()) {
      strike(player, shooter, damage);
    }
    return Outcome.QUIET;
  }

  private void burst(PlayerRef player, Loc at, LivingRef shooter) {
    TragoulCues.play(this, at, TragOulDeclarations.CUE_BONE_REBUKE,
        TragoulCues.toward(at, shooter.location().add(0D, shooter.height() * 0.6D, 0D)).integer("phase", 0).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.25D)
            .sound(Sounds.ENTITY_SKELETON_HURT, 0.5F, 0.6F));
  }

  private void strike(PlayerRef player, LivingRef shooter, double damage) {
    if (!shooter.isValid() || shooter.isDead() || !canDamageTarget(player, shooter)) {
      return;
    }
    ThornsHits.strike(this, player, shooter, damage);
    ThornsHits.drain(this, player, shooter, ThornsHits.drain(player));
    Loc hit = shooter.location().add(0D, shooter.height() * 0.6D, 0D);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_BONE_REBUKE, FxArgs.builder().integer("phase", 1).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 8, 0.3D)
            .sound(Sounds.ITEM_TRIDENT_HIT, 0.5F, 1.2F));
  }

  @ConfigDescription("An arrow Untouchable sidesteps at a sprint comes back as a bone shard that hits the shooter with Crimson Tide's thorns.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shard damage as a multiple of Crimson Tide's thorns, at levels 1, 2 and 3.", impact = "Higher values make each dodge hit the shooter harder.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Shard damage as a multiple of Crimson Tide's thorns when the shooter is a player.", impact = "Lower values make archers who are players safer.")
    double playerMultiplier = 1D;
    @ConfigDoc(value = "Farthest shooter, in blocks, that gets a shard.", impact = "Higher values reach more distant archers.")
    double range = 48D;
    @ConfigDoc(value = "Milliseconds before the same shooter can get another shard.", impact = "Lower values let one shooter take shards more often.")
    long perShooterCooldownMillis = 1_000L;
  }
}
