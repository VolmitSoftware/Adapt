package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterKit;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Hunter, first ability: an unseen melee hit starts Apex Predator's focus ramp near the top of its cap
 * and outlines the target for you, and the ramp then carries from one target to the next through a pack when you reach
 * the next one inside the carry window.
 */
public final class StalkersRamp extends PairAbility<StalkersRamp.Config> {
  private static final GlowLayer OUTLINE = new GlowLayer(Id.adapt("glow/stealth_stalkers_ramp"), 75);

  private final Map<UUID, Chain> chains = playerState();

  public StalkersRamp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().seedByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().carryMillisByLevel, level), 1), 2);
  }

  /** Runs before Apex Predator's own handler, so the hit that seeds or carries the ramp already lands on it. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !HunterRamp.ramps(e)) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    Chain chain = chains.get(player.uuid());
    long window = byLevel(getConfig().carryMillisByLevel, combat.level());
    boolean carried = chain != null && !chain.target().equals(target.uuid()) && chain.stacks() > 1
        && AdaptApi.clock().millis() - chain.at() <= window;
    boolean unseen = StealthKit.unseenBy(player, target);
    if (unseen || carried) {
      fire(player, target, target.location(), false,
          new Strike(unseen, carried ? chain.stacks() : 0, carried ? chain.where() : null));
    }
  }

  /** Remembers the ramp the hit left, once Apex Predator has counted it. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !HunterRamp.ramps(e)) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    long now = AdaptApi.clock().millis();
    int stacks = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    if (stacks > 0) {
      chains.put(player.uuid(), new Chain(target.uuid(), stacks, now, target.location()));
    }
  }

  /** A kill starts the carry window from the moment of death. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Chain chain = killer == null ? null : chains.get(killer.uuid());
    if (chain != null && chain.target().equals(e.entity().uuid())) {
      chains.put(killer.uuid(), new Chain(chain.target(), chain.stacks(), AdaptApi.clock().millis(), e.entity().location()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    if (strike == null || target == null || apex == null) {
      return Outcome.MISSED;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int landing = strike.carried();
    if (strike.unseen()) {
      landing = Math.max(landing, (int) Math.round(cap * byLevel(getConfig().seedByLevel, use.level())));
    }
    landing = Math.min(cap, landing);
    if (landing > 1) {
      HunterRamp.openAt(player, target, landing - 1);
    }
    if (strike.unseen() && !(target instanceof PlayerRef)) {
      ViewerGlowPort.current().setFor(OUTLINE, target, player, SkillMaterial.HUNTER_BLOOD, getConfig().outlineTicks);
    }
    addStat(player, "stealth.stalkers-ramp.ramps", 1);
    Loc at = target.location().add(0, target.height() * 0.5D, 0);
    FxArgs.Builder args = FxArgs.builder().number("stacks", landing).number("cap", cap);
    if (strike.from() != null) {
      args.vector("from", strike.from().position().add(0, 1D, 0));
    }
    cue(at, new FxCue(StealthDeclarations.cue("stalkers_ramp"), args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.only(player)
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 6, 0.3D, 1.0F)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.5F, 0.8F));
    return Outcome.QUIET;
  }

  @Override
  public void unregister() {
    chains.clear();
    super.unregister();
  }

  private record Strike(boolean unseen, int carried, Loc from) {
  }

  private record Chain(UUID target, int stacks, long at, Loc where) {
  }

  @ConfigDescription("An unseen hit starts Apex Predator's ramp near the top and outlines the target; the ramp carries to your next target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Apex Predator's cap an unseen hit starts the ramp at, at levels 1, 2 and 3.", impact = "Higher values make the opening hits stronger.")
    double[] seedByLevel = {0.75D, 1D, 1D};
    @ConfigDoc(value = "How long after a target dies or you switch the ramp still carries to the next target, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values forgive a slower chain.")
    long[] carryMillisByLevel = {7000L, 11_000L, 15_000L};
    @ConfigDoc(value = "How long an unseen hit outlines the target for you, in ticks.", impact = "Higher values keep the target outlined longer.")
    int outlineTicks = 200;
  }
}
