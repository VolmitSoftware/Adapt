package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Blocking, second ability: a shield bash on a creature that cannot see you staggers it for a few
 * seconds and blinds everything around it, and you stay hidden. Small creatures die to Death Mark as usual, so the
 * bash path is covered by Death Mark's own rule. A staggered creature cannot be staggered again for a while after.
 */
public final class BlindsideBash extends ShieldAbility<BlindsideBash.Config> {
  static final Id CUE = StealthDeclarations.cue("blindside_bash");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final DataKey<Long> IMMUNE_UNTIL = DataKey.adapt("blindside_bash_immune", DataCodecs.LONG);
  private static final Rgb SLATE = new Rgb(120, 128, 140);
  private static final int MAX_JUDGED = 256;

  private final Map<UUID, Judged> judged = new ConcurrentHashMap<>();

  private record Judged(UUID striker, long atMillis) {
  }

  public BlindsideBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().staggerTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(getConfig().splashRadius, 0), 2);
    statLore(v, Format.duration(getConfig().immunityMillis, 0), 3);
  }

  /**
   * Judged before the bash's own damage lands: an airborne shield strike on a creature that cannot see you is quiet, so
   * the hit neither provokes the creature nor ends your veil. The bash itself is confirmed afterwards.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef striker) || !(e.entity() instanceof LivingRef target) || target.isDead()
        || getActiveLevel(striker) <= 0 || striker.isOnGround() || striker.fallDistance() <= 0F
        || !BlockingShields.isShield(striker.inventory().offHand()) || !unaware(striker, target)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (judged.size() >= MAX_JUDGED) {
      judged.values().removeIf((Judged old) -> now - old.atMillis() > getConfig().judgeMillis);
    }
    judged.put(target.uuid(), new Judged(striker.uuid(), now));
    StealthCore.quietHit(striker, target.uuid(), getConfig().quietTicks);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    Judged before = judged.remove(target.uuid());
    boolean judgedHit = before != null && before.striker().equals(striker.uuid())
        && AdaptApi.clock().millis() - before.atMillis() <= getConfig().judgeMillis;
    if (target.isDead() || (!judgedHit && (bash.source() == BashLanded.Source.BULWARK_BASH || !unaware(striker, target)))) {
      return;
    }
    fire(striker, target, target.location(), false, bash);
  }

  /** No stagger or immunity on it, not after you, and Stealth's detection rules say it cannot see you. */
  boolean unaware(PlayerRef player, LivingRef target) {
    Long immune = target.data().get(IMMUNE_UNTIL);
    if (Roots.dazed(target) || (immune != null && immune > AdaptApi.clock().millis())) {
      return false;
    }
    if (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return false;
    }
    return StealthKit.unseenBy(player, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || target.isDead() || context(BashLanded.class) == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    PlayerRef striker = use.player();
    int ticks = byLevel(c.staggerTicksByLevel, use.level());
    int held;
    if (target instanceof PlayerRef victim) {
      held = Math.max(c.playerSlowTicks, c.playerShieldDisableTicks);
      victim.addEffect(EffectInstance.of(SLOWNESS, c.playerSlowTicks, c.playerSlowAmplifier));
      victim.setCooldown(SHIELD, c.playerShieldDisableTicks);
    } else if (Roots.daze(this, target, ticks, striker)) {
      held = ticks;
    } else {
      return Outcome.MISSED;
    }
    target.data().set(IMMUNE_UNTIL, AdaptApi.clock().millis() + (held * 50L) + c.immunityMillis);
    StealthCore.quietHit(striker, target.uuid(), c.followQuietTicks);
    splash(striker, target);
    show(striker, target, held);
    addStat(striker, "stealth.blindside-bash.staggers", 1);
    return Outcome.QUIET;
  }

  /** Everything near the target is shoved off it, blinded, and loses you as its target. */
  private void splash(PlayerRef striker, LivingRef target) {
    Config c = getConfig();
    Vec3 center = target.location().position();
    for (EntityRef entity : StealthCore.nearbyEntities(target.location(), c.splashRadius,
        (EntityRef candidate) -> (candidate instanceof MobRef || candidate instanceof PlayerRef)
            && !candidate.uuid().equals(target.uuid()) && !candidate.uuid().equals(striker.uuid()))) {
      LivingRef other = (LivingRef) entity;
      boolean player = other instanceof PlayerRef;
      if (other.isDead() || (!player && TargetRules.claimed(other)) || !TargetRules.harmable(this, striker, other)) {
        continue;
      }
      Vec3 away = other.location().position().subtract(center).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(c.splashKnockback);
      StealthCore.quietHit(striker, other.uuid(), c.followQuietTicks);
      AdaptApi.scheduler().runEntity(other, () -> {
        other.setVelocity(push.add(0D, c.splashLift, 0D));
        other.addEffect(EffectInstance.of(BLINDNESS, c.blindTicks, 0));
        if (other instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(striker.uuid())) {
          LoseTarget.dropOwned(mob);
        }
      });
    }
  }

  private void show(PlayerRef striker, LivingRef target, int ticks) {
    Loc feet = target.location();
    double radius = getConfig().splashRadius;
    FxArgs args = FxArgs.builder().entity("target", target.uuid()).number("height", target.height())
        .number("radius", radius).integer("ticks", ticks).build();
    cue(feet, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, striker, (FxEmitter fx) ->
        fx.particle(Particles.CRIT, 6, 0D, 0.4D, 0D, 0.3D, 0.1D).particle(Particles.SMOKE, 8, 0D, 0.4D, 0D, 0.4D, 0.02D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 0.55F));
    StealthFx.pack(this, feet.add(0D, 0.4D, 0D), striker, PackLook.SHOCK_RING, SLATE, radius * 2D, 6, null);
  }

  @Override
  public void unregister() {
    judged.clear();
    super.unregister();
  }

  @ConfigDescription("A shield bash on a creature that cannot see you staggers it, blinds the creatures around it and keeps you hidden.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the bashed creature is held at levels 1, 2 and 3, in ticks.", impact = "Higher values give a longer opening.")
    int[] staggerTicksByLevel = {40, 60, 60};
    @ConfigDoc(value = "Radius around the target in which creatures are shoved and blinded, in blocks.", impact = "Higher values reach more creatures.")
    double splashRadius = 3D;
    @ConfigDoc(value = "Ticks of Blindness for creatures around the target.", impact = "Higher values blind them longer.")
    int blindTicks = 40;
    @ConfigDoc(value = "Horizontal shove for creatures around the target.", impact = "Higher values throw them further.")
    double splashKnockback = 0.6D;
    @ConfigDoc(value = "Upward shove for creatures around the target.", impact = "Higher values lift them higher.")
    double splashLift = 0.25D;
    @ConfigDoc(value = "Milliseconds after a stagger ends before the same creature can be staggered again.", impact = "Lower values let one creature be held more often.")
    long immunityMillis = 15_000L;
    @ConfigDoc(value = "Ticks of Slowness a player hit this way gets instead of a stagger.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Amplifier of that Slowness; 1 is Slowness II.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Ticks a player's shield stays disabled instead of a stagger.", impact = "Higher values leave players without a shield longer.")
    int playerShieldDisableTicks = 60;
    @ConfigDoc(value = "Ticks the bash hit itself provokes nothing and ends no veil.", impact = "Higher values keep slower hit reports quiet.")
    int quietTicks = 4;
    @ConfigDoc(value = "Ticks after a stagger in which your hits on it and the creatures around it stay quiet.", impact = "Higher values keep the follow-up hidden longer.")
    int followQuietTicks = 40;
    @ConfigDoc(value = "Milliseconds between an unseen strike being judged and its bash confirming.", impact = "Higher values accept slower bash reports.")
    long judgeMillis = 1_500L;
  }
}
