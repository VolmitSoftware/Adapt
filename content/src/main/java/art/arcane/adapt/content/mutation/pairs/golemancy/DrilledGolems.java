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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;


/**
 * Golemancy leading Swords, first ability: your golems fighting near you while you hold a sword strike with your
 * Bloody Blade bleed, Poisoned Blade poison and Hamstring slow, each at part of your own level.
 */
public final class DrilledGolems extends PairAbility<DrilledGolems.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BLEED = Id.minecraft("generic");
  private static final Rgb BLEED_TINT = SkillMaterial.TRAGOUL_BLOOD;
  private static final Rgb POISON_TINT = new Rgb(0x5A, 0x9A, 0x28);
  private static final Rgb SLOW_TINT = new Rgb(0x78, 0x90, 0xAA);
  private static final Id SWEEP = Id.minecraft("entity.player.attack.sweep");
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public DrilledGolems(MutationSlot slot) {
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
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !ownerHoldsSword(hit.owner()) || !ownerNear(hit)
        || !golems.ready(hit.golem().id(), System.currentTimeMillis())) {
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
    MobRef golem = hit.body();
    boolean bled = bleed > 0D;
    boolean poisoned = poison > 0D;
    boolean slowed = hamstring > 0D;
    double height = target.height();
    cue(target.location().add(0D, height * 0.6D, 0D), new FxCue(GolemancyDeclarations.CUE_BLADE_TRAIL, FxArgs.builder()
            .number("yaw", golem.location().yaw()).flag("bleed", bled).flag("poison", poisoned).flag("slow", slowed).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> {
          emitter.particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D);
          if (bled) {
            emitter.dustBurst(BLEED_TINT, 2, 0.15D, 1F);
          }
          if (poisoned) {
            emitter.dustBurst(POISON_TINT, 2, 0.15D, 1F);
          }
          if (slowed) {
            emitter.dustBurst(SLOW_TINT, 2, 0.15D, 1F);
          }
          emitter.sound(SWEEP, 0.5F, 1.2F);
        });
    HudStatus.cooldown(owner, this, getConfig().golemCooldownMillis);
    return Outcome.INSTANT;
  }

  private static boolean ownerHoldsSword(PlayerRef owner) {
    ItemRef hand = owner.inventory().mainHand();
    return hand != null && !hand.isEmpty() && ItemKinds.isSword(hand);
  }

  private boolean ownerNear(Golems.Hit hit) {
    Loc owner = hit.owner().location();
    Loc golem = hit.body().location();
    double reach = getConfig().ownerRadius;
    return owner.sameWorld(golem) && owner.distanceSquared(golem) <= reach * reach;
  }

  @ConfigDescription("Your golems fighting near you while you hold a sword strike with your Bloody Blade, Poisoned Blade and Hamstring.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your own level of each sword adaptation the golem fights with, at levels 1, 2 and 3.", impact = "Higher values make golem sword hits nastier.")
    double[] shareByLevel = {0.65D, 0.85D, 1D};
    @ConfigDoc(value = "Time each golem waits between two hits that carry your sword effects, in milliseconds.", impact = "Lower values let effects land more often.")
    long golemCooldownMillis = 3_000L;
    @ConfigDoc(value = "Blocks from the golem within which you must stand, sword in hand.", impact = "Higher values let golems farther from you carry your sword skills.")
    double ownerRadius = 16D;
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
