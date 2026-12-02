package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/** Blocking leading Brewing, second ability: a parry gives you a short dose of the last helpful potion you drank. */
public final class ParryTonic extends ShieldAbility<ParryTonic.Config> {
  private static final Map<Id, Rgb> VIAL_COLORS = Map.ofEntries(
      Map.entry(Id.minecraft("speed"), Rgb.of(0x33EBFF)), Map.entry(Id.minecraft("strength"), Rgb.of(0xFFC700)),
      Map.entry(Id.minecraft("regeneration"), Rgb.of(0xCD5CAB)), Map.entry(Id.minecraft("fire_resistance"), Rgb.of(0xFF9900)),
      Map.entry(Id.minecraft("water_breathing"), Rgb.of(0x98DAC0)), Map.entry(Id.minecraft("invisibility"), Rgb.of(0xF6F6F6)),
      Map.entry(Id.minecraft("night_vision"), Rgb.of(0xC2FF66)), Map.entry(Id.minecraft("jump_boost"), Rgb.of(0xFDFF84)),
      Map.entry(Id.minecraft("absorption"), Rgb.of(0x2552A5)), Map.entry(Id.minecraft("resistance"), Rgb.of(0x9146F0)),
      Map.entry(Id.minecraft("haste"), Rgb.of(0xD9C043)), Map.entry(Id.minecraft("slow_falling"), Rgb.of(0xF3CFB9)),
      Map.entry(Id.minecraft("luck"), Rgb.of(0x59C106)), Map.entry(Id.minecraft("health_boost"), Rgb.of(0xF87D23)),
      Map.entry(Id.minecraft("instant_health"), Rgb.of(0xF82423)), Map.entry(Id.minecraft("conduit_power"), Rgb.of(0x1DC2D1)),
      Map.entry(Id.minecraft("dolphins_grace"), Rgb.of(0x88A3BE)));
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
    GuardFx.cue(this, p.location().add(0, 1D, 0), BlockingDeclarations.CUE_TONIC, FxArgs.builder().color("tint", vialColor(drunk.type())).build(),
        FxPriority.COMBAT, p, (FxEmitter fx) -> fx
            .particle(Particles.HAPPY_VILLAGER, 8, 0, 0.3D, 0.5D, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 1.3F));
    return Outcome.lasting(p, ticks);
  }

  /** The vanilla swirl colour of {@code effect}, or a warm tonic pink for one the table does not know. */
  public static Rgb vialColor(Id effect) {
    return VIAL_COLORS.getOrDefault(effect, Rgb.of(0xF06AA8));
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
