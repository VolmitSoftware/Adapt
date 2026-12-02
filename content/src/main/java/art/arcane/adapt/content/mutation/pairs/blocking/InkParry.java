package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/** Blocking leading Seaborne, second ability: a wet Perfect Guard parry inks the attacker and the monsters by it. */
public final class InkParry extends ShieldAbility<InkParry.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  public InkParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && SeaborneWet.isWet(defender)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().blindTicksByLevel, use.level());
    attacker.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
    double radius = getConfig().cloudRadius;
    int inked = 0;
    for (EntityRef near : attacker.nearbyEntities(radius, radius, radius)) {
      if (inked >= getConfig().maxInked) {
        break;
      }
      if (near instanceof LivingRef monster && !(near instanceof PlayerRef) && near.has(EntityTrait.MONSTER)
          && !near.uuid().equals(attacker.uuid())) {
        monster.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
        GuardFx.layer(monster, LayerSpec.of(BlockingDeclarations.LAYER_INK).forTicks(ticks));
        inked++;
      }
    }
    GuardFx.layer(attacker, LayerSpec.of(BlockingDeclarations.LAYER_INK).forTicks(ticks));
    Loc face = attacker.eyeLocation();
    GuardFx.cue(this, face, BlockingDeclarations.CUE_INK, GuardFx.args("radius", radius), FxPriority.COMBAT, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.SQUID_INK, 24, 0, radius * 0.3D, radius * 0.2D, radius * 0.3D, 0.05D)
            .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.8F, 0.6F));
    return Outcome.lasting(attacker, ticks);
  }

  @ConfigDescription("A Perfect Guard parry while you are wet blinds the attacker and the monsters near it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of blindness at levels 1, 2 and 3.", impact = "Higher values keep the attacker blind longer.")
    int[] blindTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Blocks around the attacker the ink reaches.", impact = "Higher values blind more of the crowd.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Most monsters besides the attacker one burst can blind.", impact = "Lower values cap work in large crowds.")
    int maxInked = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
