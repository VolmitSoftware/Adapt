package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Rift, first ability: a Last Rites save blinks you to a safe spot nearby and drains every mob that was
 * hunting you, healing you for what they lose.
 */
public final class VoidRites extends RitesSaveAbility<VoidRites.Config> {
  private static final int SAMPLES = 24;

  public VoidRites(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    RitesSaves.Save save = context(RitesSaves.Save.class);
    if (save == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double drain = byLevel(getConfig().drainByLevel, level);
    int drained = 0;
    for (MobRef hunter : save.hunters()) {
      if (hunter.isValid() && !hunter.isDead() && canDamageTarget(player, hunter)) {
        drained++;
        AdaptApi.scheduler().runEntity(hunter, () -> drain(player, hunter, drain));
      }
    }
    Loc destination = destination(save.at(), byLevel(getConfig().blinkByLevel, level));
    if (destination != null) {
      fx(save.at().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .burst(Particles.PORTAL, 24, 0.6D)
          .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 1F, 0.7F);
      player.teleport(destination.withRotation(player.location().yaw(), player.location().pitch()), TeleportCause.PLUGIN);
    }
    return destination != null || drained > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void drain(PlayerRef player, MobRef hunter, double amount) {
    if (!hunter.isValid() || hunter.isDead()) {
      return;
    }
    double before = hunter.health() + hunter.absorption();
    hunter.setNoDamageTicks(0);
    AbilityDamage.deal(hunter, amount, player);
    double lost = Math.max(0D, before - (hunter.isDead() ? 0D : hunter.health() + hunter.absorption()));
    fx(hunter.location().add(0, hunter.height() * 0.6D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .dustBurst(6, 0.3D, 1F);
    if (lost > 0D) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && !player.isDead()) {
          player.setHealth(Math.min(player.maxHealth(), player.health() + lost));
        }
      });
    }
  }

  /** The farthest safe spot within {@code reach} of {@code origin}, or null when none was found. */
  private static @Nullable Loc destination(Loc origin, double reach) {
    double near = Math.max(2D, reach * 0.5D);
    Loc best = null;
    double bestDistance = -1D;
    for (int sample = 0; sample < SAMPLES; sample++) {
      double angle = (Math.PI * 2D * sample) / SAMPLES;
      double distance = sample % 2 == 0 ? reach : near + ((reach - near) * 0.5D);
      Loc feet = origin.add(Math.cos(angle) * distance, 0D, Math.sin(angle) * distance);
      if (!AdaptApi.scheduler().owns(feet)) {
        continue;
      }
      Loc resolved = RiftVoidEscape.resolveStandable(feet.world().blockAt(feet), 4);
      if (resolved != null && resolved.distanceSquared(origin) > bestDistance) {
        bestDistance = resolved.distanceSquared(origin);
        best = resolved;
      }
    }
    return best;
  }

  @ConfigDescription("A Last Rites save blinks you to a safe spot and drains the mobs that were hunting you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest blink from where you were saved, in blocks, at levels 1, 2 and 3.", impact = "Higher values carry you further from the fight.")
    double[] blinkByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Health drained from each mob that was hunting you, at levels 1, 2 and 3.", impact = "Higher values hurt the hunters more and heal you more.")
    double[] drainByLevel = {1D, 2D, 3D};
  }
}
