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
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Blocking leading Brewing, first ability: a thrown potion that hits your raised shield does not break on you. A
 * helpful one is taken in at part of its length, and from level 2 a harmful one flies back at its thrower.
 */
public final class SplashCatch extends ShieldAbility<SplashCatch.Config> {
  private static final Set<Id> THROWN = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"),
      Id.minecraft("potion"));
  private final BlockingMirror mirror = new BlockingMirror(this, "splash-catch-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));

  public SplashCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"), Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().takenShareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().sendBackLevel, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef potion = e.projectile();
    if (THROWN.contains(potion.type()) && e.hitEntity() instanceof PlayerRef p && p.isBlocking()
        && BlockingShields.held(this, p) && BlockingParry.faces(p, potion, 0.15D) && getActiveLevel(p) > 0) {
      fire(p, BlockingParry.attacker(potion), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent hit = context(ProjectileHitEvent.class);
    PlayerRef p = use.player();
    if (hit == null || !hit.projectile().isValid()) {
      return Outcome.MISSED;
    }
    ProjectileRef potion = hit.projectile();
    List<EffectInstance> effects = effects(potion.item());
    RegistryLookup registries = AdaptApi.platform().host().registries();
    boolean harmful = false;
    for (EffectInstance effect : effects) {
      harmful |= registries.effectCategory(effect.type()) == EffectCategory.HARMFUL;
    }
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    if (harmful) {
      if (use.level() < getConfig().sendBackLevel || !mirror.accepting()
          || !mirror.reflect(p, potion, new BlockingMirror.Shot(1D, 1D, 0L, 0.08D, 0.8D))) {
        return Outcome.MISSED;
      }
      hit.setCancelled(true);
      return Outcome.INSTANT;
    }
    double share = byLevel(getConfig().takenShareByLevel, use.level());
    for (EffectInstance effect : effects) {
      int ticks = effect.isInfinite() ? EffectInstance.INFINITE : Math.max(1, (int) Math.round(effect.durationTicks() * share));
      p.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    }
    hit.setCancelled(true);
    ItemRef bottle = potion.item();
    if (bottle != null && !bottle.isEmpty()) {
      GuardFx.flyIn(bottle, potion.location(), p);
    }
    potion.remove();
    cue(p.eyeLocation(), new FxCue(BlockingDeclarations.CUE_SPLASH_DRAIN, FxArgs.builder().vector("direction", p.eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.particle(Particles.HAPPY_VILLAGER, 8, 0, 0.3D, 0.3D, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> effects(@Nullable ItemRef item) {
    List<EffectInstance> effects = new ArrayList<>();
    if (item == null || item.isEmpty()) {
      return effects;
    }
    item.potionContents().ifPresent((PotionContents contents) -> {
      if (contents.potion() != null) {
        effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
      }
      effects.addAll(contents.customEffects());
    });
    return effects;
  }

  @ConfigDescription("Thrown potions that hit your raised shield are caught: helpful ones taken in, harmful ones sent back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a caught helpful potion's length you take in at levels 1, 2 and 3.", impact = "Higher values keep more of the effect.")
    double[] takenShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Level from which harmful potions fly back at their thrower.", impact = "Lower values send them back sooner.")
    int sendBackLevel = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 9_000L, 6_000L};
    }
  }
}
