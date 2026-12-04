package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Hunter, third ability: clods of mud or clay stick to what they hit, slowing it and putting
 * Predator Focus stacks on it that your next melee hit on that mob spends for extra damage.
 */
public final class MudClod extends PairAbility<MudClod.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Marks focus = new Marks();

  public MudClod(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().stacksByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0
        && Digging.is(hit.block(), "mud", "clay", "muddy_mangrove_roots")) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = Marks.meleeAttacker(e);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    double stacks = focus.spend(e, (ItemRef item) -> true);
    if (!Double.isNaN(stacks)) {
      fire(owner, e.entity(), e.entity().location(), false, new Strike(e, (int) stacks));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    focus.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit != null) {
      int ticks = byLevel(getConfig().slowTicksByLevel, use.level());
      hit.target().addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
      focus.mark(use.player(), hit.target(), byLevel(getConfig().stacksByLevel, use.level()), getConfig().focusMillis);
      ExcavationFidelity.layer(hit.target(), "mud_lump", byLevel(getConfig().stacksByLevel, use.level()), null, ticks);
      ExcavationFidelity.cue(this, hit.target().location().add(0D, 0.5D, 0D), "mud_splat", FxArgs.builder()
              .vector("direction", use.player().location().direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC,
          use.player(), (FxEmitter fx) -> fx.particle(Particles.ITEM_SLIME, 8, 0, 0.2D, 0, 0.3D, 0.02D));
      return Outcome.INSTANT;
    }
    Strike strike = context(Strike.class);
    if (strike == null || strike.stacks() <= 0) {
      return Outcome.MISSED;
    }
    strike.event().setDamage(strike.event().damage() * (1D + (strike.stacks() * getConfig().focusPerStack)));
    return Outcome.INSTANT;
  }

  private record Strike(EntityDamageByEntityEvent event, int stacks) {
  }

  @ConfigDescription("Mud and clay clods slow what they hit and mark it for a focused melee hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness from a mud or clay clod at levels 1, 2 and 3, in ticks.", impact = "Higher values slow the target longer.")
    int[] slowTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Slowness amplifier of the sticking clod.", impact = "Higher values slow the target more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Predator Focus stacks a clod puts on its target at levels 1, 2 and 3.", impact = "Higher values make the follow-up hit stronger.")
    int[] stacksByLevel = {1, 1, 2};
    @ConfigDoc(value = "Extra melee damage share per stack spent.", impact = "Higher values make each stack count for more.")
    double focusPerStack = 0.15D;
    @ConfigDoc(value = "Milliseconds the stacks wait for your melee hit.", impact = "Higher values give you longer to close in.")
    long focusMillis = 6000L;
  }
}
