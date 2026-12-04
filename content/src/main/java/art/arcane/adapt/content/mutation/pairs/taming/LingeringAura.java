package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Chronos, third ability: Pack Leader Aura's Speed and Regeneration stay on your pets for a while after
 * they leave its radius.
 */
public final class LingeringAura extends PairAbility<LingeringAura.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private final Map<UUID, Map<UUID, LivingRef>> inside = playerState();

  public LingeringAura(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"));
    requires(Alpha.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lingerTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    inside.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Alpha alpha = PairAbility.owned(Alpha.ID, Alpha.class);
    int alphaLevel = alpha == null || !alpha.isEnabled() ? 0 : alpha.getActiveLevel(player);
    if (alphaLevel <= 0) {
      inside.remove(player.uuid());
      return Outcome.MISSED;
    }
    double radius = alpha.getAuraRadius(alphaLevel);
    List<LivingRef> near = TamePets.near(player, radius);
    Map<UUID, LivingRef> now = new HashMap<>();
    for (LivingRef pet : near) {
      if (pet.location().distanceSquared(player.location()) <= radius * radius) {
        now.put(pet.uuid(), pet);
      }
    }
    Map<UUID, LivingRef> before = inside.put(player.uuid(), now);
    if (before == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().lingerTicksByLevel, use.level());
    int amplifier = alpha.getAuraAmplifier(alphaLevel);
    int lingered = 0;
    for (Map.Entry<UUID, LivingRef> left : before.entrySet()) {
      LivingRef pet = left.getValue();
      if (!now.containsKey(left.getKey()) && pet.isValid() && !pet.isDead()) {
        GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_LINGER).forTicks(ticks));
        AdaptApi.scheduler().runEntity(pet, () -> {
          pet.addEffect(EffectInstance.of(SPEED, ticks, amplifier).withParticles(false));
          pet.addEffect(EffectInstance.of(REGENERATION, ticks, amplifier).withParticles(false));
        });
        lingered++;
      }
    }
    return lingered > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Pack Leader Aura's Speed and Regeneration stay on pets after they leave it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the aura's effects linger at levels 1, 2 and 3.", impact = "Higher values keep pets buffed longer.")
    int[] lingerTicksByLevel = {100, 200, 300};
  }
}
