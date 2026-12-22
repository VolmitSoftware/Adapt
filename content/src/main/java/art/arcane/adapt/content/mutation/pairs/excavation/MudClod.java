package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Hunter, third ability: wet clods stick to what they hit, slowing it and putting Predator Focus
 * stacks on it that your next melee hit on that mob spends for extra damage. A clod is wet when it is mud or clay,
 * when water touched the ground it was dug from, or when the thrower stands in water or rain.
 */
public final class MudClod extends PairAbility<MudClod.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  static final Id MUD = Id.minecraft("mud");
  static final Id CLAY = Id.minecraft("clay");
  private final Marks focus = new Marks();
  private final Map<UUID, Long> wetDig = new ConcurrentHashMap<>();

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

  /**
   * Remembers a shovel dig of ground water touched, since the clod lands after the block is gone. Plane and bore
   * breaks land a tick after the dig, while its clod is still flying, so they leave the record alone.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || BonusBreaks.isActive(player)) {
      return;
    }
    if (Digging.shovelDig(e) && getActiveLevel(player) > 0 && DryDig.wet(e.block())) {
      wetDig.put(player.uuid(), System.currentTimeMillis());
    } else {
      wetDig.remove(player.uuid());
    }
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0 && wet(hit)) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  private boolean wet(Clods.Hit hit) {
    Long dug = wetDig.get(hit.owner().uuid());
    return Digging.is(hit.block(), "mud", "clay", "muddy_mangrove_roots")
        || (dug != null && System.currentTimeMillis() - dug <= getConfig().wetDigMillis) || Digging.wet(hit.owner());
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
    wetDig.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit != null) {
      int ticks = byLevel(getConfig().slowTicksByLevel, use.level());
      hit.target().addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
      focus.mark(use.player(), hit.target(), byLevel(getConfig().stacksByLevel, use.level()), getConfig().focusMillis);
      ExcavationFidelity.layer(hit.target(), "mud_lump", byLevel(getConfig().stacksByLevel, use.level()), null,
          lumpTicks(getConfig().focusMillis));
      Id block = Digging.is(hit.block(), "clay") ? CLAY : MUD;
      ExcavationFidelity.cue(this, hit.target().location().add(0D, 0.5D, 0D), "mud_splat", FxArgs.builder()
              .vector("direction", use.player().location().direction()).id("block", block).build(), FxPriority.COMBAT,
          FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> {
            BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
            if (state != null) {
              fx.particle(Particles.blockCrack(state), 8, 0, 0.2D, 0, 0.3D, 0.02D);
            }
          });
      return Outcome.INSTANT;
    }
    Strike strike = context(Strike.class);
    if (strike == null || strike.stacks() <= 0) {
      return Outcome.MISSED;
    }
    strike.event().setDamage(strike.event().damage() * (1D + (strike.stacks() * getConfig().focusPerStack)));
    EntityRef target = strike.event().entity();
    FidelityKit.hide(target, ExcavationFidelity.cueId("mud_lump"));
    Loc contact = FxAnchors.contact(target, use.player().location());
    ExcavationFidelity.cue(this, target.location().add(0D, target.height() * 0.55D, 0D), "mud_strike", FxArgs.builder()
            .vector("contact", contact.position()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> {
          BlockStateRef state = AdaptApi.platform().host().items().blockState(MUD);
          if (state != null) {
            fx.particle(Particles.blockCrack(state), 4, 0, 0, 0, 0.2D, 0.03D);
          }
          fx.particle(Particles.DAMAGE_INDICATOR, 1, 0, 0, 0, 0.1D, 0.02D);
        });
    return Outcome.INSTANT;
  }

  private record Strike(EntityDamageByEntityEvent event, int stacks) {
  }

  /** Ticks the mud lump stays on a marked mob: as long as its focus stacks wait for the melee hit. */
  static int lumpTicks(long focusMillis) {
    return (int) Math.max(1L, focusMillis / 50L);
  }

  @ConfigDescription("Wet clods slow what they hit and mark it for a focused melee hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slowness from a wet clod at levels 1, 2 and 3, in ticks.", impact = "Higher values slow the target longer.")
    int[] slowTicksByLevel = {30, 50, 70};
    @ConfigDoc(value = "Slowness amplifier of the sticking clod.", impact = "Higher values slow the target more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Predator Focus stacks a clod puts on its target at levels 1, 2 and 3.", impact = "Higher values make the follow-up hit stronger.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Extra melee damage share per stack spent.", impact = "Higher values make each stack count for more.")
    double focusPerStack = 0.15D;
    @ConfigDoc(value = "Milliseconds the stacks wait for your melee hit.", impact = "Higher values give you longer to close in.")
    long focusMillis = 6000L;
    @ConfigDoc(value = "Milliseconds a dig of ground water touched keeps its clod wet.", impact = "Higher values cover longer clod flights.")
    long wetDigMillis = 3000L;
  }
}
