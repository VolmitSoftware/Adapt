package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Hunter, first ability: an unseen melee hit starts a Predator Focus ramp on the target already part
 * way up and opens a Blood Trail on it, so the chase after an ambush hits hard from the first swing. Later hits on the
 * same target keep climbing the ramp until it lapses.
 */
public final class StalkersRamp extends PairAbility<StalkersRamp.Config> {
  private static final GlowLayer TRAIL_LAYER = new GlowLayer(Id.adapt("glow/stealth_stalkers_ramp"), 75);
  private static final Rgb BLOOD_TRAIL = new Rgb(168, 24, 24);

  private final Map<UUID, Ramp> ramps = new ConcurrentHashMap<>();

  public StalkersRamp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().startShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    LivingRef target = combat.target();
    long now = System.currentTimeMillis();
    Ramp ramp = ramps.get(player.uuid());
    if (ramp != null && ramp.target().equals(target.uuid()) && now <= ramp.until()) {
      int stacks = Math.min(getConfig().rampCap, ramp.stacks() + 1);
      ramps.put(player.uuid(), new Ramp(target.uuid(), stacks, now + getConfig().decayMillis));
      e.setDamage(e.damage() * multiplier(stacks));
      return;
    }
    if (StealthKit.unseenBy(player, target)) {
      fire(player, target, target.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ramps.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    int stacks = Math.max(1, (int) Math.round(getConfig().rampCap * byLevel(getConfig().startShareByLevel, use.level())));
    ramps.put(use.player().uuid(), new Ramp(target.uuid(), stacks, System.currentTimeMillis() + getConfig().decayMillis));
    e.setDamage(e.damage() * multiplier(stacks));
    if (!(target instanceof PlayerRef)) {
      trail(use.player(), target);
    }
    cue(target.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("pilfer")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx
        .burst(Particles.DAMAGE_INDICATOR, 6, 0.3D));
    return Outcome.lasting(target, getConfig().trailTicks);
  }

  /** Marks the target for the attacker alone: a client outline, else a private glow lifted when the trail ends. */
  private void trail(PlayerRef player, LivingRef target) {
    int ticks = getConfig().trailTicks;
    if (UnarmedFx.outline("stealth/stalkers_ramp", player, target, BLOOD_TRAIL, ticks)
        || !ViewerGlowPort.current().set(TRAIL_LAYER, target, player, GlowColor.RED)) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> ViewerGlowPort.current().unset(TRAIL_LAYER, target, player), ticks);
  }

  private double multiplier(int stacks) {
    return 1D + (stacks * getConfig().perStackBonus);
  }

  @Override
  public void unregister() {
    ramps.clear();
    super.unregister();
  }

  private record Ramp(UUID target, int stacks, long until) {
  }

  @ConfigDescription("An unseen hit starts a damage ramp on the target part way up and marks it with a blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the full ramp an ambush starts at, at levels 1, 2 and 3.", impact = "Higher values make the first hits stronger.")
    double[] startShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most ramp stacks, as Predator Focus counts them.", impact = "Higher values let the chase hit harder.")
    int rampCap = 6;
    @ConfigDoc(value = "Damage added per ramp stack, as a share of the hit.", impact = "Higher values make each stack count more.")
    double perStackBonus = 0.07D;
    @ConfigDoc(value = "Time without a hit on the target before the ramp lapses, in milliseconds.", impact = "Higher values forgive slower chases.")
    long decayMillis = 3_500L;
    @ConfigDoc(value = "How long the blood trail marks the target, in ticks.", impact = "Higher values keep the target outlined longer.")
    int trailTicks = 200;
  }
}
