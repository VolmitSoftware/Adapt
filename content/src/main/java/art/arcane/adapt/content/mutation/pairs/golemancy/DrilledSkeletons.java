package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Golemancy leading Swords, first ability: a bone golem with a sword fights with your Bloody Blade bleed, Poisoned
 * Blade poison and Hamstring slow, each at part of your own level.
 */
public final class DrilledSkeletons extends PairAbility<DrilledSkeletons.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BLEED = Id.minecraft("generic");
  private static final Rgb BLEED_TINT = new Rgb(170, 20, 30);
  private static final Rgb POISON_TINT = new Rgb(90, 160, 40);
  private static final Rgb SLOW_TINT = new Rgb(120, 140, 170);
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public DrilledSkeletons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.BONE || getActiveLevel(hit.owner()) <= 0
        || !holdsSword(hit.body()) || !golems.ready(hit.golem().id(), System.currentTimeMillis())) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    LivingRef target = use.target();
    if (hit == null || target == null || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    double share = byLevel(getConfig().shareByLevel, use.level());
    double bleed = share * Golems.level(SwordsBloodyBlade.ID, owner);
    double poison = share * Golems.level(SwordsPoisonedBlade.ID, owner);
    double hamstring = share * Golems.level(SwordsHamstring.ID, owner);
    if (bleed <= 0D && poison <= 0D && hamstring <= 0D) {
      return Outcome.MISSED;
    }
    golems.start(hit.golem().id(), System.currentTimeMillis(), getConfig().golemCooldownMillis);
    if (bleed > 0D) {
      int pulses = Math.max(1, (int) Math.round(bleed * getConfig().bleedPulsesPerLevel));
      for (int pulse = 1; pulse <= pulses; pulse++) {
        AdaptApi.scheduler().runEntity(target, () -> {
          if (!target.isDead()) {
            PeriodicDamage.pulse(target, () -> target.damage(getConfig().bleedDamagePerPulse, BLEED));
          }
        }, pulse * 20L);
      }
    }
    if (poison > 0D) {
      target.addEffect(EffectInstance.of(POISON, Math.max(20, (int) Math.round(poison * getConfig().poisonTicksPerLevel)), 0));
    }
    if (hamstring > 0D) {
      target.addEffect(EffectInstance.of(SLOWNESS, Math.max(20, (int) Math.round(hamstring * getConfig().slowTicksPerLevel)),
          hamstring >= getConfig().strongSlowLevel ? 1 : 0));
    }
    List<Rgb> blades = new ArrayList<>(3);
    if (bleed > 0D) {
      blades.add(BLEED_TINT);
    }
    if (poison > 0D) {
      blades.add(POISON_TINT);
    }
    if (hamstring > 0D) {
      blades.add(SLOW_TINT);
    }
    MobRef golem = hit.body();
    double yaw = Math.toDegrees(Math.atan2(-golem.location().direction().x(), golem.location().direction().z()));
    for (int index = 0; index < blades.size(); index++) {
      boolean first = index == 0;
      cue(target.location().add(0, 1 + index * 0.15D, 0), new FxCue(GolemancyDeclarations.CUE_BLADE_TRAIL, FxArgs.builder()
              .color("color", blades.get(index)).number("yaw", yaw).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter emitter) -> {
            if (first) {
              emitter.burst(Particles.DAMAGE_INDICATOR, 3, 0.3D);
            }
          });
    }
    return Outcome.INSTANT;
  }

  private static boolean holdsSword(MobRef golem) {
    ItemRef hand = golem.equipment(EquipmentSlot.MAIN_HAND);
    return hand != null && !hand.isEmpty() && ItemKinds.isSword(hand);
  }

  @ConfigDescription("Bone golems that hold a sword fight with your Bloody Blade, Poisoned Blade and Hamstring.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your own level of each sword adaptation the golem fights with, at levels 1, 2 and 3.", impact = "Higher values make golem sword hits nastier.")
    double[] shareByLevel = {0.5D, 0.7D, 1D};
    @ConfigDoc(value = "Time each golem waits between two hits that carry your sword effects, in milliseconds.", impact = "Lower values let effects land more often.")
    long golemCooldownMillis = 3_000L;
    @ConfigDoc(value = "Bleed damage dealt each second while a bleed lasts.", impact = "Higher values make bleeds hurt more.")
    double bleedDamagePerPulse = 1D;
    @ConfigDoc(value = "Seconds a bleed lasts per level of Bloody Blade the golem fights with.", impact = "Higher values make bleeds last longer.")
    double bleedPulsesPerLevel = 1D;
    @ConfigDoc(value = "Poison ticks per level of Poisoned Blade the golem fights with.", impact = "Higher values poison for longer.")
    double poisonTicksPerLevel = 40D;
    @ConfigDoc(value = "Slowness ticks per level of Hamstring the golem fights with.", impact = "Higher values slow for longer.")
    double slowTicksPerLevel = 30D;
    @ConfigDoc(value = "Hamstring level, after the share, from which the slow is Slowness II.", impact = "Lower values give the stronger slow sooner.")
    double strongSlowLevel = 3D;
  }
}
