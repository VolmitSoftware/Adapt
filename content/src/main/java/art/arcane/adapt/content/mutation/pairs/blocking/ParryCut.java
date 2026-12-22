package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Blocking leading Swords, first ability: a parry with a sword in hand cuts the attacker at once and opens a bleed. */
public final class ParryCut extends ShieldAbility<ParryCut.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef player, double damage) -> {
  });

  public ParryCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_sword"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().hitShareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().hamstringLevel, 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ItemKinds.isSword(defender.inventory().mainHand())) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    double swing = defender.attributeValue(Attributes.ATTACK_DAMAGE);
    double damage = (Double.isNaN(swing) ? getConfig().fallbackSwordDamage : swing) * byLevel(getConfig().hitShareByLevel, use.level());
    boolean hamstring = use.level() >= getConfig().hamstringLevel;
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (!attacker.isValid() || attacker.isDead()) {
        return;
      }
      AbilityDamage.deal(attacker, damage, defender);
      bleed.start(attacker, defender, getConfig().bleedPerPulse, SwordBleed.procCount(getConfig().bleedMillis));
      if (hamstring) {
        AdaptAttributeService.get().applyTimed(attacker, getId().toString(), "hamstring", Attributes.MOVEMENT_SPEED,
            -getConfig().hamstringSlow, AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().hamstringTicks);
      }
    });
    GuardFx.layer(attacker, LayerSpec.of(BlockingDeclarations.LAYER_BLEED).forTicks((int) (getConfig().bleedMillis / 50L)));
    GuardFx.cue(this, attacker.location().add(0, 1D, 0), BlockingDeclarations.CUE_SLASH,
        GuardFx.toward(attacker.location().position().subtract(defender.location().position())), FxPriority.COMBAT, defender,
        (FxEmitter emitter) -> emitter
            .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A parry with a sword in your main hand cuts the attacker at once and makes it bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your sword hit the cut deals at levels 1, 2 and 3.", impact = "Higher values make the cut hit harder.")
    double[] hitShareByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Sword hit used when the attack damage attribute cannot be read.", impact = "Higher values make the cut hit harder on such servers.")
    double fallbackSwordDamage = 6D;
    @ConfigDoc(value = "Bleed damage per pulse, as Bloody Blade deals.", impact = "Higher values make the bleed hurt more.")
    double bleedPerPulse = 0.5D;
    @ConfigDoc(value = "How long the bleed lasts, in milliseconds.", impact = "Higher values bleed longer.")
    long bleedMillis = 1_000L;
    @ConfigDoc(value = "Level from which the cut also hamstrings.", impact = "Lower values give the slow sooner.")
    int hamstringLevel = 3;
    @ConfigDoc(value = "Share of movement speed the hamstring takes away.", impact = "Higher values slow harder.")
    double hamstringSlow = 0.3D;
    @ConfigDoc(value = "Ticks the hamstring lasts.", impact = "Higher values slow longer.")
    int hamstringTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
