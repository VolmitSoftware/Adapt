package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.Unaware;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Stealth, third ability: when a mob spots you while you hold an axe, a thrown axe on it soon after throws
 * splinters in its eyes. It goes blind and you slip into Shadowmeld at once.
 */
public final class BlindingSplinter extends PairAbility<BlindingSplinter.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final Map<UUID, Long> spotted = new ConcurrentHashMap<>();
  private final Hideout hideout = new Hideout();

  public BlindingSplinter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(Worldsplitter.ID);
    AxesKit.onStealthImpact(this, Id.adapt("axes/pair/blinding_splinter"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().rearBonus, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void blindside(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || e.isCancelled() || AbilityDamage.dealing() || !Unaware.rear(hit.attacker(), hit.target())
        || !TargetRules.harmable(this, hit.attacker(), hit.target()) || Mutations.farmed(hit.attacker(), hit.target())) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().rearBonus, hit.level())));
    int cap = AxesKit.sunderCap(hit.attacker());
    if (cap > 0 && !(hit.target() instanceof PlayerRef) && !TargetRules.claimed(hit.target())) {
      AxesKit.addSunder(hit.attacker(), hit.target(), cap);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !ItemKinds.isAxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    if (spotted.size() < getConfig().maxTracked) {
      spotted.put(e.entity().uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onHidden(EntityTargetEvent e) {
    hideout.target(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    Long until = spotted.remove(target.uuid());
    if (until != null && until >= System.currentTimeMillis() && canDamageTarget(player, target)) {
      fire(player, target, target.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hideout.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int blind = (int) (byLevel(getConfig().blindMillisByLevel, use.level()) / 50L);
    target.addEffect(EffectInstance.of(BLINDNESS, blind, 0));
    hideout.hide(player, getConfig().meldTicks);
    AxeFidelity.layer(target, AxesDeclarations.LAYER_DARK_EYES, 1, blind);
    AxesKit.cue(this, target.eyeLocation(), AxesDeclarations.CUE_SPLINTER_BURST, FxArgs.EMPTY, FxPriority.COMBAT, player,
        () -> fx(target.eyeLocation(), FxPriority.COMBAT, FxKind.AESTHETIC, player).burst(Particles.SMOKE, 1, 0.06D));
    return Outcome.lasting(target, blind);
  }

  @Override
  public void unregister() {
    spotted.clear();
    super.unregister();
  }

  @ConfigDescription("A thrown axe on a mob that just spotted you blinds it and slips you into Shadowmeld at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the mob stays blind at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to vanish.")
    long[] blindMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Milliseconds after a mob spots you that a throw at it counts.", impact = "Higher values give more time to throw.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Ticks of Shadowmeld concealment the splinters give you.", impact = "Higher values keep you hidden longer.")
    int meldTicks = 60;
    @ConfigDoc(value = "Most mobs remembered as having spotted someone at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;

    @ConfigDoc(value = "Extra melee damage from behind at each level.", impact = "Higher values reward flanking.")
    double[] rearBonus = {0.3D, 0.5D, 0.7D};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 24_000L, 18_000L};
    }
  }
}
