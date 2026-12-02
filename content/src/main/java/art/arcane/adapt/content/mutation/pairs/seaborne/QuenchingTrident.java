package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Nether, first ability: a trident hit on a burning target quenches it in a blinding burst of steam. */
public final class QuenchingTrident extends PairAbility<QuenchingTrident.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  private final Cooldowns quenched = cooldowns();

  public QuenchingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(byLevel(getConfig().damageByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || target.fireTicks() <= 0
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)
        || !quenched.isReady(target.uuid(), getConfig().perTargetMillis)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    quenched.mark(target.uuid());
    e.setDamage(e.damage() + byLevel(getConfig().damageByLevel, level));
    target.setFireTicks(0);
    if (FieldPort.current().available()) {
      FieldPort.current().open(target.location().add(0D, target.height() * 0.5D, 0D),
          FieldSpec.builder(AdaptIds.EntityStyles.FIELD, byLevel(getConfig().radiusByLevel, level))
              .shape(FieldSpec.Shape.SPHERE, byLevel(getConfig().radiusByLevel, level))
              .lifetimeTicks(getConfig().blindTicks)
              .owner(player)
              .blocksSight()
              .args(FxArgs.builder().id("look", SeaborneDeclarations.Cues.QUENCH).build())
              .build());
    }
    for (LivingRef nearby : SeaborneKit.around(player, target.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (nearby.has(EntityTrait.MONSTER)) {
        AdaptApi.scheduler().runEntity(nearby, () -> nearby.addEffect(EffectInstance.of(BLINDNESS, getConfig().blindTicks, 0)));
      }
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.STEAM_BURST, FxArgs.builder().number("radius", byLevel(getConfig().radiusByLevel, level)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 24, 0D, 0D, 0D, byLevel(getConfig().radiusByLevel, level) * 0.4D, 0.05D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.9F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Trident hits on a burning target put the fire out for extra damage and blind monsters nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of the quenching hit at levels 1, 2 and 3.", impact = "Higher values make the steam burst hit harder.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Radius in blocks the steam blinds monsters in at levels 1, 2 and 3.", impact = "Higher values blind more of a crowd.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks of blindness the steam gives.", impact = "Higher values keep monsters blind longer.")
    int blindTicks = 60;
    @ConfigDoc(value = "Shortest time between two quenches of the same target, in milliseconds.", impact = "Lower values let one target be quenched again sooner.")
    long perTargetMillis = 10_000L;
  }
}
