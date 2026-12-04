package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** Seaborne leading Stealth, first ability: Ink Veil's cloud works as a Smoke Pellet, hiding you and dropping aggro. */
public final class InkShroud extends PairAbility<InkShroud.Config> {
  private static final Rgb INK = new Rgb(24, 22, 34);
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  public InkShroud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(SeaborneInkVeil.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      InkWatch.watch(e, (PlayerRef owner, List<LivingRef> blinded) -> fire(owner, null, owner.location(), false));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withParticles(false));
    if (FieldPort.current().available() && shroud(player, ticks)) {
      return Outcome.INSTANT;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().radius)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
      }
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .particle(Particles.SQUID_INK, 20, 0D, 0D, 0D, 1D, 0.02D);
    return Outcome.INSTANT;
  }

  private boolean shroud(PlayerRef player, int ticks) {
    FieldSpec.Builder spec = FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, getConfig().shroudRadius)
        .shape(FieldSpec.Shape.SPHERE, getConfig().shroudRadius)
        .lifetimeTicks(ticks)
        .owner(player)
        .blocksSight()
        .onEnter((Field field, EntityRef entered) -> {
          if (entered instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
            mob.setTarget(null);
          }
        });
    if (StealthFx.attachSmoke(this, player, spec, getConfig().shroudRadius, ticks, StealthFx.smokeTint(INK), player)
        .isEmpty()) {
      return false;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().radius)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
      }
    }
    return true;
  }

  @ConfigDescription("Ink Veil's cloud works like a Smoke Pellet: you turn invisible inside it and mobs in it drop their target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks you stay invisible at levels 1, 2 and 3.", impact = "Higher values hide you longer.")
    int[] ticksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Radius of the cloud in which mobs lose you, in blocks.", impact = "Higher values shake off more mobs.")
    double radius = 6D;
    @ConfigDoc(value = "Radius of the ink that hides you, in blocks, where the cloud blocks sight.", impact = "Higher values hide you in a larger cloud.")
    double shroudRadius = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
