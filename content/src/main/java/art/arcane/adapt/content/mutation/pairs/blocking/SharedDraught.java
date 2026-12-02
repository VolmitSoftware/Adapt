package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Blocking leading Brewing, third ability: covering an ally with Interpose shares your helpful potion effects with them. */
public final class SharedDraught extends ShieldAbility<SharedDraught.Config> {
  private static final Rgb DRAUGHT = Rgb.of(0x7FD36B);
  private final Map<UUID, Map<UUID, Long>> shared = playerState();

  public SharedDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"), Hook.INTERPOSE);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shareTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(getConfig().perAllyMillis, 0), 2);
  }

  @Override
  protected void onInterpose(PlayerRef guard, PlayerRef ally, EntityDamageEvent hit, double redirected) {
    Long last = shared.computeIfAbsent(guard.uuid(), (UUID id) -> new ConcurrentHashMap<>()).get(ally.uuid());
    if (last == null || System.currentTimeMillis() - last >= getConfig().perAllyMillis) {
      fire(guard, ally, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef ally = use.target();
    PlayerRef guard = use.player();
    if (ally == null) {
      return Outcome.MISSED;
    }
    RegistryLookup registries = AdaptApi.platform().host().registries();
    int ticks = byLevel(getConfig().shareTicksByLevel, use.level());
    List<EffectInstance> helpful = new ArrayList<>();
    for (EffectInstance effect : guard.effects()) {
      if (registries.effectCategory(effect.type()) == EffectCategory.BENEFICIAL && !effect.ambient()) {
        helpful.add(EffectInstance.of(effect.type(), effect.isInfinite() ? ticks : Math.min(ticks, effect.durationTicks()), effect.amplifier()));
      }
    }
    if (helpful.isEmpty()) {
      return Outcome.MISSED;
    }
    shared.computeIfAbsent(guard.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(ally.uuid(), System.currentTimeMillis());
    AdaptApi.scheduler().runEntity(ally, () -> {
      for (EffectInstance effect : helpful) {
        ally.addEffect(effect);
      }
    });
    GuardFx.tether(this, guard, ally, BlockingDeclarations.CUE_INTERPOSE, DRAUGHT, guard, (FxEmitter none) -> {
    });
    cue(ally.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_DRAUGHT_SHARE, FxArgs.builder().color("tint", DRAUGHT).build()), FxPriority.COMBAT, FxKind.AESTHETIC, guard, (FxEmitter fallback) -> fallback
        .particle(Particles.HAPPY_VILLAGER, 12, 0, 0.3D, 0.6D, 0.3D, 0.05D));
    return Outcome.lasting(ally, ticks);
  }

  @ConfigDescription("Covering an ally with Interpose shares your helpful potion effects with them for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the shared effects last at levels 1, 2 and 3, never longer than you have left.", impact = "Higher values keep the ally buffed longer.")
    int[] shareTicksByLevel = {100, 160, 200};
    @ConfigDoc(value = "Time before the same ally can be shared with again, in milliseconds.", impact = "Lower values share more often.")
    long perAllyMillis = 20_000L;
  }
}
