package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Hunter, second ability: a landed bash roots a mob and starts your Apex Predator ramp on it already
 * climbing. Without Apex Predator the bash gives a flat bonus on the next few hits instead. Players are slowed, not
 * rooted, and start with fewer stacks; bosses take the stacks but are never rooted.
 */
public final class SnareBash extends ShieldAbility<SnareBash.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEASH_KNOT = Id.minecraft("entity.leash_knot.place");
  private final Map<UUID, Bonus> bonuses = playerState();

  public SnareBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("string"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.rootTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.f(byLevel(c.stacksByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(c.playerStacksByLevel, level), 0), 3);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (canDamageTarget(striker, target)) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    boolean player = target instanceof PlayerRef;
    int ticks = byLevel(c.rootTicksByLevel, level);
    if (player) {
      AdaptApi.scheduler().runEntity(target, () -> target.addEffect(EffectInstance.of(SLOWNESS, c.playerSlowTicks, c.playerSlowAmplifier)
          .withParticles(false)));
    } else if (!TargetRules.isBoss(target)) {
      AdaptAttributeService.get().applyTimed(target, getId().toString(), "root", Attributes.MOVEMENT_SPEED,
          HunterSnares.rootSpeedScalar(c.rootAmplifier), AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(Vec3.ZERO), 1);
    }
    seed(p, target, level, player);
    FxArgs args = FxArgs.builder().vector("direction", target.location().position().subtract(p.location().position())).build();
    GuardFx.cue(this, target, BlockingDeclarations.CUE_SNARE, args, FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback.particle(Particles.dust(SkillMaterial.HUNTER_HIDE, 0.8F), 8, 0, 0.3D, 0, 0.25D, 0.01D)
            .sound(LEASH_KNOT, 0.8F, 1F).sound(Sounds.BLOCK_NOTE_BLOCK_BASEDRUM, 0.5F, 0.6F));
    return Outcome.lasting(target, player ? 0 : ticks);
  }

  /** Apex stacks on the target, or the flat bonus on the next hits when Apex Predator is not held. */
  private void seed(PlayerRef p, LivingRef target, int level, boolean player) {
    Config c = getConfig();
    int stacks = byLevel(player ? c.playerStacksByLevel : c.stacksByLevel, level);
    ApexPredator apex = owned(ApexPredator.ID, ApexPredator.class);
    if (apex != null && apex.seedStacks(p, target, stacks) > 0) {
      bonuses.remove(p.uuid());
      return;
    }
    double bonus = byLevel(c.flatBonusByLevel, level) * (player ? c.playerShare : 1D);
    bonuses.put(p.uuid(), new Bonus(target.uuid(), c.flatHits, bonus, System.currentTimeMillis() + c.flatMillis));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.causingEntity() instanceof PlayerRef p) || !e.damager().uuid().equals(p.uuid()) || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Bonus held = bonuses.get(p.uuid());
    if (held == null || !held.target().equals(e.entity().uuid()) || getActiveLevel(p) <= 0) {
      return;
    }
    if (System.currentTimeMillis() > held.until() || held.hits() <= 1) {
      bonuses.remove(p.uuid());
    } else {
      bonuses.put(p.uuid(), new Bonus(held.target(), held.hits() - 1, held.bonus(), held.until()));
    }
    if (System.currentTimeMillis() <= held.until()) {
      e.setDamage(e.damage() * (1D + held.bonus()));
    }
  }

  private record Bonus(UUID target, int hits, double bonus, long until) {
  }

  @ConfigDescription("A landed bash roots a mob in place and starts your Apex Predator ramp on it already climbing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a mob is rooted at levels 1, 2 and 3; bosses are never rooted.", impact = "Higher values hold the mob longer.")
    int[] rootTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Root strength as Snare Line's amplifier; 6 or more stops it entirely.", impact = "Higher values slow the held mob more.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Apex Predator stacks put on a mob at levels 1, 2 and 3, up to Apex's own cap.", impact = "Higher values make the follow-up hits land harder.")
    int[] stacksByLevel = {4, 6, 8};
    @ConfigDoc(value = "Apex Predator stacks put on a player at levels 1, 2 and 3.", impact = "Higher values make hits on players land harder.")
    int[] playerStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks a player is slowed instead of rooted.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on a player; 1 is Slowness II.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Bonus on your next hits at levels 1, 2 and 3 when you hold no Apex Predator.", impact = "Higher values hit harder without Apex.")
    double[] flatBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Hits that flat bonus lasts for.", impact = "Higher values keep the bonus longer.")
    int flatHits = 3;
    @ConfigDoc(value = "Milliseconds the flat bonus waits for its hits before it lapses.", impact = "Higher values give more time to follow up.")
    long flatMillis = 10_000L;
    @ConfigDoc(value = "Share of the flat bonus a player target takes.", impact = "Higher values hit players harder.")
    double playerShare = 0.5D;
  }
}
