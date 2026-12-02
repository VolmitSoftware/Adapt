package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed leading Agility, second ability: hurling a mob in mid air pushes you off it like a Wall Jump. */
public final class GrappleVault extends HurlAbility<GrappleVault.Config> {
  public GrappleVault(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().launchShareByLevel, level), 0), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    if (!player.isOnGround()) {
      fire(player, target, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.isOnGround()) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().launchShareByLevel, use.level());
    double heft = use.target() == null ? 1D : HoldPort.current().holding(use.target())
        .map((Hold hold) -> Math.min(2D, 1D / UnarmedHolds.throwScale(hold.mass()))).orElse(1D);
    if (!UnarmedFx.impulse(player, UnarmedDeclarations.VAULT, getConfig().wallJumpPush * share * heft,
        getConfig().wallJumpLift * share)) {
      Vec3 away = UnarmedKit.flatLook(player).multiply(-getConfig().wallJumpPush * share);
      player.setVelocity(new Vec3(away.x(), getConfig().wallJumpLift * share, away.z()));
    }
    player.setFallDistance(0F);
    cue(player.location(), new FxCue(UnarmedDeclarations.cue("vault_push"), FxArgs.builder()
        .vector("direction", UnarmedKit.flatLook(player).multiply(-1D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.CLOUD, 6, 0.2D, 0.1D, 0.2D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hurling a mob with Grapple in mid air pushes you off it like a Wall Jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a wall launch you get at levels 1, 2 and 3.", impact = "Higher values launch you farther.")
    double[] launchShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Sideways push of a full wall launch.", impact = "Higher values push you farther away.")
    double wallJumpPush = 0.8D;
    @ConfigDoc(value = "Upward speed of a full wall launch.", impact = "Higher values lift you higher.")
    double wallJumpLift = 0.7D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
