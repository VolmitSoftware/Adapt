package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Agility, first ability: a melee hit landed at a run keeps Slipstream's built speed through the stop
 * the hit causes, and the faster the run, the larger the share of the hit Crimson Tide siphons.
 */
public final class RunThemDry extends PairAbility<RunThemDry.Config> {
  private static final Id DRINK = Id.minecraft("entity.generic.drink");
  private final Map<UUID, Long> carriedUntil = playerState();
  private final Map<UUID, Long> footfallAt = playerState();
  private Subscription factor = Subscription.NONE;

  public RunThemDry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_boots"));
    requires(Slipstream.ID, CrimsonTide.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(1D + byLevel(getConfig().multiplierPerBonusByLevel, level), 2), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    factor = CrimsonTide.siphonMultiplier(getId(), this::siphonFactor);
  }

  @Override
  public void unregister() {
    factor.cancel();
    super.unregister();
  }

  /** The multiplier on Crimson Tide's siphon share and cap for a hit {@code player} lands on {@code victim}. */
  double siphonFactor(PlayerRef player, LivingRef victim) {
    int level = getActiveLevel(player);
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (level <= 0 || slipstream == null || !requirementsMet(player) || !running(player, slipstream)) {
      return 1D;
    }
    double factor = 1D + (slipstream.bonus(player) * byLevel(getConfig().multiplierPerBonusByLevel, level));
    return victim instanceof PlayerRef ? Math.min(factor, getConfig().playerMultiplierCap) : factor;
  }

  private boolean running(PlayerRef player, Slipstream slipstream) {
    Long until = carriedUntil.get(player.uuid());
    return player.isSprinting() || slipstream.sliding(player) || (until != null && until >= System.currentTimeMillis());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || getActiveLevel(player) <= 0) {
      return;
    }
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (slipstream != null && running(player, slipstream)) {
      fire(player, victim, null, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = footfallAt.get(player.uuid());
    if (last != null && now - last < getConfig().footfallMillis) {
      return;
    }
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (slipstream == null || slipstream.bonus(player) < getConfig().footfallBonus || !requirementsMet(player)) {
      return;
    }
    footfallAt.put(player.uuid(), now);
    TragoulCues.play(this, player.location().add(0D, 0.1D, 0D), TragOulDeclarations.CUE_RUN_THEM_DRY,
        FxArgs.builder().integer("yaw", TragoulCues.headingYaw(player)).build(), FxPriority.TRAIL, player,
        (FxEmitter fx) -> fx.dustBurst(SkillMaterial.TRAGOUL_BLOOD, 2, 0.15D, 0.6F));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    EntityRef victim = use.target();
    if (slipstream == null || victim == null) {
      return Outcome.MISSED;
    }
    slipstream.carry(player, getConfig().carryMillis);
    carriedUntil.put(player.uuid(), System.currentTimeMillis() + getConfig().carryMillis);
    Loc from = FxAnchors.contact(victim, player.location());
    Loc chest = FxAnchors.contact(player, victim.location());
    TragoulCues.play(this, from, TragOulDeclarations.CUE_RUN_THEM_DRY,
        TragoulCues.toward(from, chest).integer("hit", 1).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .line(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.6F), chest.x(), chest.y(), chest.z(), 8)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 0.7F).sound(DRINK, 0.2F, 0.9F));
    return Outcome.QUIET;
  }

  @ConfigDescription("A melee hit landed at a run keeps Slipstream's speed through the stop, and the faster the run, the more of the hit Crimson Tide siphons.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crimson Tide's siphon share and per-second cap grow by this much per point of Slipstream bonus, at levels 1, 2 and 3.", impact = "Higher values heal more from a hit at full run speed.")
    double[] multiplierPerBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Highest siphon multiplier against a player.", impact = "Lower values make fights against players safer.")
    double playerMultiplierCap = 1.25D;
    @ConfigDoc(value = "Milliseconds after a hit in which a sprint stop counts as carried, as after a slide.", impact = "Higher values keep the run through a longer stop.")
    long carryMillis = 750L;
    @ConfigDoc(value = "Slipstream bonus, as a share of walking speed, from which footfalls leave red dust.", impact = "Lower values show dust at slower runs.")
    double footfallBonus = 0.6D;
    @ConfigDoc(value = "Milliseconds between footfall puffs.", impact = "Lower values leave a denser dust line.")
    long footfallMillis = 250L;
  }
}
