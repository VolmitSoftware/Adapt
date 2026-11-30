package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/** Blocking leading Brewing, second ability: a parry gives you a short dose of the last helpful potion you drank. */
public final class ParryTonic extends ShieldAbility<ParryTonic.Config> {
  private final Map<UUID, EffectInstance> lastDrunk = playerState();

  public ParryTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"), Hook.PARRY);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().doseTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void drank(EntityPotionEffectEvent e) {
    EffectInstance effect = e.newEffect();
    if (e.cause() == EntityPotionEffectEvent.Cause.POTION_DRINK && effect != null && e.entity() instanceof PlayerRef p
        && getActiveLevel(p) > 0
        && AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.BENEFICIAL) {
      lastDrunk.put(p.uuid(), effect);
    }
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (lastDrunk.containsKey(defender.uuid())) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    EffectInstance drunk = lastDrunk.get(p.uuid());
    if (drunk == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().doseTicksByLevel, use.level());
    EffectInstance held = p.effect(drunk.type());
    if (held != null && (held.isInfinite() || (held.amplifier() >= drunk.amplifier() && held.durationTicks() >= ticks))) {
      return Outcome.MISSED;
    }
    p.addEffect(EffectInstance.of(drunk.type(), ticks, drunk.amplifier()));
    fx(p.location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .particle(Particles.HAPPY_VILLAGER, 8, 0, 0.3D, 0.5D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 1.3F);
    return Outcome.lasting(p, ticks);
  }

  @ConfigDescription("A parry gives you a short dose of the last helpful potion you drank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of the dose at levels 1, 2 and 3.", impact = "Higher values keep the effect longer.")
    int[] doseTicksByLevel = {80, 120, 160};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
